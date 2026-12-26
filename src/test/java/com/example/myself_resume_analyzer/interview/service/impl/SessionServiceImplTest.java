package com.example.myself_resume_analyzer.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.interview.entity.Session;
import com.example.myself_resume_analyzer.interview.mapper.AnswerMapper;
import com.example.myself_resume_analyzer.interview.mapper.SessionMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class SessionServiceImplTest {

    private SessionServiceImpl service;
    private SessionMapper sessionMapper;
    private AnswerMapper answerMapper;
    private RedisTemplate redisTemplate;
    private ValueOperations valueOperations;

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        service = new SessionServiceImpl();
        sessionMapper = mock(SessionMapper.class);
        answerMapper = mock(AnswerMapper.class);
        redisTemplate = mock(RedisTemplate.class);
        valueOperations = mock(ValueOperations.class);
        when(redisTemplate.opsForValue()).thenReturn(valueOperations);

        ReflectionTestUtils.setField(service, "interviewSessionMapper", sessionMapper);
        ReflectionTestUtils.setField(service, "answerMapper", answerMapper);
        ReflectionTestUtils.setField(service, "redisTemplate", redisTemplate);
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteSessionKeepsResumeMappingThatPointsToAnotherSession() {
        Session session = ownedSession();
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(valueOperations.get("interview:resume:100")).thenReturn("newer-session");

        Result result = service.deleteSession("session-old", 1L);

        assertEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        verify(redisTemplate).delete("interview_session:session-old");
        verify(redisTemplate, never()).delete("interview:resume:100");
        verify(answerMapper).delete(any(Wrapper.class));
        verify(sessionMapper).delete(any(Wrapper.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void deleteSessionRemovesResumeMappingWhenItBelongsToThisSession() {
        Session session = ownedSession();
        when(sessionMapper.selectOne(any(Wrapper.class))).thenReturn(session);
        when(valueOperations.get("interview:resume:100")).thenReturn("session-old");

        Result result = service.deleteSession("session-old", 1L);

        assertEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        verify(redisTemplate).delete("interview_session:session-old");
        verify(redisTemplate).delete("interview:resume:100");
    }

    private static Session ownedSession() {
        Session session = new Session();
        session.setSessionId("session-old");
        session.setUserId(1L);
        session.setResumeId(100L);
        return session;
    }
}
