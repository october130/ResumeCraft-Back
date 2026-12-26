package com.example.myself_resume_analyzer.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.interview.entity.Answer;
import com.example.myself_resume_analyzer.interview.entity.Session;
import com.example.myself_resume_analyzer.interview.mapper.AnswerMapper;
import com.example.myself_resume_analyzer.interview.mapper.SessionMapper;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionTemplate;

import java.util.List;
import java.util.function.Consumer;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InterviewEvaluationLeaseTest {

    private static final String AI_JSON = """
            {"scores":[{"score":80,"feedback":"good","referenceAnswer":"ref"}],
             "overallScore":85,"overallFeedback":"ok","strengths":["s"],"improvements":["i"]}
            """;

    private SessionMapper sessionMapper;
    private AnswerMapper answerMapper;
    private AiChatService aiChatService;
    private TransactionTemplate transactions;
    private InterviewEvaluationStreamServiceImpl service;

    @BeforeEach
    void setUp() {
        sessionMapper = mock(SessionMapper.class);
        answerMapper = mock(AnswerMapper.class);
        aiChatService = mock(AiChatService.class);
        transactions = mock(TransactionTemplate.class);
        doAnswer(inv -> {
            Consumer<?> action = inv.getArgument(0);
            action.accept(null);
            return null;
        }).when(transactions).executeWithoutResult(any());

        service = new InterviewEvaluationStreamServiceImpl();
        ReflectionTestUtils.setField(service, "interviewSessionMapper", sessionMapper);
        ReflectionTestUtils.setField(service, "answerMapper", answerMapper);
        ReflectionTestUtils.setField(service, "aiChatService", aiChatService);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(service, "transactions", transactions);
    }

    @Test
    void activeLeaseBlocksSecondEvaluation() {
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(completedSession());
        when(sessionMapper.update(isNull(), any(Wrapper.class))).thenReturn(0);

        IllegalStateException ex = assertThrows(IllegalStateException.class, () -> service.evaluate("s-1"));

        assertTrue(ex.getMessage().contains("评估租约尚未释放"));
        verifyNoInteractions(aiChatService);
        verify(transactions, never()).executeWithoutResult(any());
    }

    @Test
    void successWritesScoresOnlyUnderLeaseOwnershipAndClearsLease() {
        Session session = completedSession();
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(sessionMapper.update(isNull(), any(Wrapper.class))).thenReturn(1);
        when(sessionMapper.update(any(Session.class), any(Wrapper.class))).thenReturn(1);
        when(answerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(answer()));
        when(answerMapper.updateById(any(Answer.class))).thenReturn(1);
        when(aiChatService.chat(anyString(), anyString())).thenReturn(AI_JSON);

        service.evaluate("s-1");

        assertEquals("EVALUATED", session.getStatus());
        assertEquals("COMPLETED", session.getEvaluateStatus());
        assertEquals(85, session.getOverallScore());
        verify(aiChatService).chat(anyString(), anyString());
        verify(answerMapper).updateById(any(Answer.class));
        ArgumentCaptor<Wrapper<Session>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(sessionMapper, times(2)).update(any(), captor.capture());
        // 第一次是租约认领，第二次是带 owner + 未过期条件的最终提交
        String finalUpdate = captor.getAllValues().get(1).getSqlSegment();
        assertTrue(finalUpdate.contains("evaluate_owner"), "final commit must guard by owner: " + finalUpdate);
        assertTrue(finalUpdate.contains("evaluate_until"), "final commit must guard by lease expiry: " + finalUpdate);
    }

    @Test
    void failureMarksFailedOnlyIfStillOwnerAndRethrowsForNoAck() {
        Session session = completedSession();
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(sessionMapper.update(isNull(), any(Wrapper.class))).thenReturn(1);
        when(answerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(answer()));
        when(aiChatService.chat(anyString(), anyString())).thenThrow(new RuntimeException("upstream 401"));

        RuntimeException ex = assertThrows(RuntimeException.class, () -> service.evaluate("s-1"));

        assertTrue(ex.getMessage().contains("面试评估失败"));
        verify(transactions, never()).executeWithoutResult(any());
        ArgumentCaptor<Wrapper<Session>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(sessionMapper, times(2)).update(isNull(), captor.capture());
        String failSet = ((UpdateWrapper<Session>) captor.getAllValues().get(1)).getSqlSet();
        assertTrue(failSet.contains("evaluate_status") && failSet.contains("evaluate_error"), "failure update: " + failSet);
        String failGuard = captor.getAllValues().get(1).getSqlSegment();
        assertTrue(failGuard.contains("evaluate_owner") && failGuard.contains("evaluate_until"),
                "failure update must only release/own valid lease: " + failGuard);
    }

    @Test
    void lostLeaseAtFinalCommitAbortsCompletion() {
        Session session = completedSession();
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(sessionMapper.update(isNull(), any(Wrapper.class))).thenReturn(1);
        when(sessionMapper.update(any(Session.class), any(Wrapper.class))).thenReturn(0); // 租约已被抢占/过期
        when(answerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(answer()));
        when(answerMapper.updateById(any(Answer.class))).thenReturn(1);
        when(aiChatService.chat(anyString(), anyString())).thenReturn(AI_JSON);

        assertThrows(RuntimeException.class, () -> service.evaluate("s-1"));

        verify(answerMapper, never()).updateById(any(Answer.class));
        verify(sessionMapper, times(2)).update(isNull(), any(Wrapper.class)); // 失败态收尾
    }

    @Test
    void nonCompletedOrAlreadyEvaluatedSessionIsSkipped() {
        Session created = completedSession();
        created.setStatus("IN_PROGRESS");
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(created);
        service.evaluate("s-1");
        verify(sessionMapper, never()).update(any(), any(Wrapper.class));
        verifyNoInteractions(aiChatService);

        Session evaluated = completedSession();
        evaluated.setEvaluateStatus("COMPLETED");
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(evaluated);
        service.evaluate("s-1");
        verify(sessionMapper, never()).update(any(), any(Wrapper.class));
    }

    private static Session completedSession() {
        Session s = new Session();
        s.setSessionId("s-1");
        s.setUserId(1L);
        s.setSkillId("java-backend");
        s.setDifficulty("mid");
        s.setStatus("COMPLETED");
        s.setEvaluateStatus("PENDING");
        s.setTotalQuestions(1);
        s.setCurrentIndex(1);
        return s;
    }

    private static Answer answer() {
        Answer a = new Answer();
        a.setId(5L);
        a.setSessionId("s-1");
        a.setQuestionIndex(0);
        a.setQuestion("Q1");
        a.setUserAnswer("A1");
        return a;
    }
}
