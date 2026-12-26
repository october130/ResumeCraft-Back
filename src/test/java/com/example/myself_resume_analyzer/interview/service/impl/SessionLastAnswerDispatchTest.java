package com.example.myself_resume_analyzer.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.interview.dto.SubmitAnswerRequestDTO;
import com.example.myself_resume_analyzer.interview.entity.Answer;
import com.example.myself_resume_analyzer.interview.entity.Session;
import com.example.myself_resume_analyzer.interview.mapper.AnswerMapper;
import com.example.myself_resume_analyzer.interview.mapper.SessionMapper;
import com.example.myself_resume_analyzer.interview.state.InterviewStatus;
import com.example.myself_resume_analyzer.interview.state.SessionStateMachine;
import com.example.myself_resume_analyzer.interview.vo.SubmitAnswerResponseVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.redisson.api.RLock;
import org.redisson.api.RedissonClient;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class SessionLastAnswerDispatchTest {

    private SessionServiceImpl service;
    private SessionMapper sessionMapper;
    private AnswerMapper answerMapper;
    private JdbcTemplate jdbc;
    private RedisTemplate redisTemplate;
    private SessionStateMachine stateMachine;
    private RLock lock;

    @BeforeEach
    void setUp() throws Exception {
        sessionMapper = mock(SessionMapper.class);
        answerMapper = mock(AnswerMapper.class);
        jdbc = mock(JdbcTemplate.class);
        redisTemplate = mock(RedisTemplate.class);
        stateMachine = mock(SessionStateMachine.class);
        RedissonClient redissonClient = mock(RedissonClient.class);
        lock = mock(RLock.class);
        when(redissonClient.getLock(anyString())).thenReturn(lock);
        when(lock.tryLock(0L, TimeUnit.SECONDS)).thenReturn(true);

        service = new SessionServiceImpl();
        ReflectionTestUtils.setField(service, "interviewSessionMapper", sessionMapper);
        ReflectionTestUtils.setField(service, "answerMapper", answerMapper);
        ReflectionTestUtils.setField(service, "jdbc", jdbc);
        ReflectionTestUtils.setField(service, "redisTemplate", redisTemplate);
        ReflectionTestUtils.setField(service, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(service, "sessionStateMachine", stateMachine);
        ReflectionTestUtils.setField(service, "redissonClient", redissonClient);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void tearDown() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void lastAnswerMarksDispatchDueInSameMethodAndCleansCacheAfterCommit() {
        Session session = session(1);
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(answerMapper.insert(any(Answer.class))).thenReturn(1);
        when(stateMachine.nextStatusAfterAnswer(session, true)).thenReturn(InterviewStatus.COMPLETED);
        when(jdbc.update(anyString(), eq("s-1"))).thenReturn(1);
        when(redisTemplate.delete("interview_session:s-1")).thenReturn(true);

        Result<SubmitAnswerResponseVO> result = service.submitAnswer(request("s-1", 0), 1L);

        assertEquals(200, result.getCode());
        assertEquals("COMPLETED", session.getStatus());
        assertNotNull(session.getCompletedAt());
        verify(jdbc).update("UPDATE interview_session SET evaluate_dispatch_at = NOW() WHERE session_id = ?", "s-1");
        verify(sessionMapper).updateById(session);
        // 提交前不清理缓存，事务提交后才清理
        verify(redisTemplate, never()).delete("interview_session:s-1");
        for (TransactionSynchronization sync : TransactionSynchronizationManager.getSynchronizations()) {
            sync.afterCommit();
        }
        verify(redisTemplate).delete("interview_session:s-1");
        verify(lock).unlock();
    }

    @Test
    void nonLastAnswerDoesNotMarkEvaluationDispatch() {
        Session session = session(2);
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(answerMapper.insert(any(Answer.class))).thenReturn(1);
        when(stateMachine.nextStatusAfterAnswer(session, false)).thenReturn(InterviewStatus.IN_PROGRESS);

        Result<SubmitAnswerResponseVO> result = service.submitAnswer(request("s-1", 0), 1L);

        assertEquals(200, result.getCode());
        assertTrue(result.getData().isHasNextQuestion());
        verifyNoInteractions(jdbc);
        verify(lock).unlock();
    }

    @Test
    void failureBeforeDispatchNeverPersistsDispatchFlag() {
        Session session = session(1);
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(answerMapper.insert(any(Answer.class))).thenThrow(new RuntimeException("db insert failed"));

        assertThrows(IllegalStateException.class, () -> service.submitAnswer(request("s-1", 0), 1L));

        verify(jdbc, never()).update(anyString(), anyString());
        verify(sessionMapper, never()).updateById(any(Session.class));
        verify(lock).unlock();
    }

    private static Session session(int totalQuestions) {
        Session s = new Session();
        s.setSessionId("s-1");
        s.setUserId(1L);
        s.setTotalQuestions(totalQuestions);
        s.setCurrentIndex(0);
        s.setStatus("IN_PROGRESS");
        s.setEvaluateStatus("PENDING");
        s.setQuestionsJson("[{\"question\":\"Q0\",\"category\":\"C0\"},{\"question\":\"Q1\",\"category\":\"C1\"}]");
        return s;
    }

    private static SubmitAnswerRequestDTO request(String sessionId, int index) {
        SubmitAnswerRequestDTO dto = new SubmitAnswerRequestDTO();
        dto.setSessionId(sessionId);
        dto.setQuestionIndex(index);
        dto.setAnswer("answer");
        return dto;
    }
}
