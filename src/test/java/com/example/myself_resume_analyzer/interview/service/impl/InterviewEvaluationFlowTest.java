package com.example.myself_resume_analyzer.interview.service.impl;

import com.example.myself_resume_analyzer.common.config.RedisStreamConfig;
import com.example.myself_resume_analyzer.interview.service.InterviewEvaluationStreamService;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Range;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.PendingMessage;
import org.springframework.data.redis.connection.stream.PendingMessages;
import org.springframework.data.redis.connection.stream.Record;
import org.springframework.data.redis.connection.stream.RecordId;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StreamOperations;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class InterviewEvaluationFlowTest {

    @Test
    void producerClaimsDueDispatchThenSendsAndLeavesFailedSendForRetry() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        StreamOperations ops = mock(StreamOperations.class);
        when(redis.opsForStream()).thenReturn(ops);
        when(ops.add(any(MapRecord.class))).thenReturn(RecordId.autoGenerate());
        when(jdbc.queryForList(anyString(), eq(String.class))).thenReturn(List.of("s-claimed-elsewhere", "s-due"));
        when(jdbc.update(anyString(), eq("s-claimed-elsewhere"))).thenReturn(0);
        when(jdbc.update(anyString(), eq("s-due"))).thenReturn(1);

        InterviewEvaluationStreamProducer producer = new InterviewEvaluationStreamProducer();
        ReflectionTestUtils.setField(producer, "jdbc", jdbc);
        ReflectionTestUtils.setField(producer, "stringRedisTemplate", redis);

        producer.dispatchDue();

        verify(ops, times(1)).add(any(MapRecord.class));
        verify(jdbc).update(anyString(), eq("s-due"));
        verify(jdbc).queryForList(anyString(), eq(String.class));
    }

    @Test
    void producerLeavesDispatchForRetryWhenStreamSendFails() {
        JdbcTemplate jdbc = mock(JdbcTemplate.class);
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        StreamOperations ops = mock(StreamOperations.class);
        when(redis.opsForStream()).thenReturn(ops);
        when(ops.add(any(MapRecord.class))).thenThrow(new RuntimeException("redis down"));
        when(jdbc.queryForList(anyString(), eq(String.class))).thenReturn(List.of("s-retry"));
        when(jdbc.update(anyString(), eq("s-retry"))).thenReturn(1);

        InterviewEvaluationStreamProducer producer = new InterviewEvaluationStreamProducer();
        ReflectionTestUtils.setField(producer, "jdbc", jdbc);
        ReflectionTestUtils.setField(producer, "stringRedisTemplate", redis);

        assertDoesNotThrow(producer::dispatchDue);
        verify(jdbc).update(anyString(), eq("s-retry"));
        verify(ops).add(any(MapRecord.class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void consumerRecoversExpiredPendingAndAcksOnlyOnSuccess() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        StreamOperations ops = mock(StreamOperations.class);
        InterviewEvaluationStreamService evaluationService = mock(InterviewEvaluationStreamService.class);
        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                mock(StreamMessageListenerContainer.class);
        when(redis.opsForStream()).thenReturn(ops);
        when(ops.pending(eq(RedisStreamConfig.INTERVIEW_STREAM_KEY), eq(RedisStreamConfig.INTERVIEW_GROUP_NAME),
                any(Range.class), anyLong()))
                .thenReturn(new PendingMessages(RedisStreamConfig.INTERVIEW_GROUP_NAME, List.of(
                        new PendingMessage(RecordId.of("100-0"), Consumer.from(RedisStreamConfig.INTERVIEW_GROUP_NAME, "old"),
                                Duration.ofMinutes(6), 1)
                )));
        MapRecord<String, String, String> record = StreamRecords.string(Map.of("sessionId", "s-ok"))
                .withStreamKey(RedisStreamConfig.INTERVIEW_STREAM_KEY).withId(RecordId.of("100-0"));
        when(ops.claim(eq(RedisStreamConfig.INTERVIEW_STREAM_KEY), eq(RedisStreamConfig.INTERVIEW_GROUP_NAME),
                anyString(), eq(Duration.ofMinutes(5)), eq(RecordId.of("100-0")))).thenReturn(List.of(record));


        InterviewEvaluationStreamConsumer consumer = consumer(redis, ops, evaluationService, container);
        consumer.recoverPending();

        verify(evaluationService).evaluate("s-ok");
        org.mockito.ArgumentCaptor<RecordId[]> ackCaptor = org.mockito.ArgumentCaptor.forClass(RecordId[].class);
        verify(ops).acknowledge(eq(RedisStreamConfig.INTERVIEW_STREAM_KEY), eq(RedisStreamConfig.INTERVIEW_GROUP_NAME), ackCaptor.capture());
        org.junit.jupiter.api.Assertions.assertEquals("100-0", ackCaptor.getValue()[0].getValue());
    }

    @Test
    @SuppressWarnings("unchecked")
    void activeLeaseFailureOnRecoveredPendingIsNotAcked() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        StreamOperations ops = mock(StreamOperations.class);
        InterviewEvaluationStreamService evaluationService = mock(InterviewEvaluationStreamService.class);
        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                mock(StreamMessageListenerContainer.class);
        when(redis.opsForStream()).thenReturn(ops);
        when(ops.pending(eq(RedisStreamConfig.INTERVIEW_STREAM_KEY), eq(RedisStreamConfig.INTERVIEW_GROUP_NAME),
                any(Range.class), anyLong()))
                .thenReturn(new PendingMessages(RedisStreamConfig.INTERVIEW_GROUP_NAME, List.of(
                        new PendingMessage(RecordId.of("200-0"), Consumer.from(RedisStreamConfig.INTERVIEW_GROUP_NAME, "old"),
                                Duration.ofMinutes(6), 1)
                )));
        MapRecord<String, String, String> record = StreamRecords.string(Map.of("sessionId", "s-busy"))
                .withStreamKey(RedisStreamConfig.INTERVIEW_STREAM_KEY).withId(RecordId.of("200-0"));
        when(ops.claim(eq(RedisStreamConfig.INTERVIEW_STREAM_KEY), eq(RedisStreamConfig.INTERVIEW_GROUP_NAME),
                anyString(), eq(Duration.ofMinutes(5)), eq(RecordId.of("200-0")))).thenReturn(List.of(record));
        org.mockito.Mockito.doThrow(new IllegalStateException("评估租约尚未释放"))
                .when(evaluationService).evaluate("s-busy");

        InterviewEvaluationStreamConsumer consumer = consumer(redis, ops, evaluationService, container);
        consumer.recoverPending();

        verify(evaluationService).evaluate("s-busy");
        verify(ops, never()).acknowledge(anyString(), anyString(), any(RecordId[].class));
    }

    @Test
    @SuppressWarnings("unchecked")
    void pendingYoungerThanFiveMinutesIsNotClaimed() {
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        StreamOperations ops = mock(StreamOperations.class);
        InterviewEvaluationStreamService evaluationService = mock(InterviewEvaluationStreamService.class);
        StreamMessageListenerContainer<String, MapRecord<String, String, String>> container =
                mock(StreamMessageListenerContainer.class);
        when(redis.opsForStream()).thenReturn(ops);
        when(ops.pending(eq(RedisStreamConfig.INTERVIEW_STREAM_KEY), eq(RedisStreamConfig.INTERVIEW_GROUP_NAME),
                any(Range.class), anyLong()))
                .thenReturn(new PendingMessages(RedisStreamConfig.INTERVIEW_GROUP_NAME, List.of(
                        new PendingMessage(RecordId.of("300-0"), Consumer.from(RedisStreamConfig.INTERVIEW_GROUP_NAME, "old"),
                                Duration.ofMinutes(4), 1)
                )));

        InterviewEvaluationStreamConsumer consumer = consumer(redis, ops, evaluationService, container);
        consumer.recoverPending();

        verify(ops, never()).claim(anyString(), anyString(), anyString(), any(Duration.class), any(RecordId[].class));
        verify(evaluationService, never()).evaluate(anyString());
    }

    private static InterviewEvaluationStreamConsumer consumer(StringRedisTemplate redis,
                                                              StreamOperations ops,
                                                              InterviewEvaluationStreamService evaluationService,
                                                              StreamMessageListenerContainer<String, MapRecord<String, String, String>> container) {
        InterviewEvaluationStreamConsumer consumer = new InterviewEvaluationStreamConsumer();
        ReflectionTestUtils.setField(consumer, "stringRedisTemplate", redis);
        ReflectionTestUtils.setField(consumer, "evaluationStreamService", evaluationService);
        ReflectionTestUtils.setField(consumer, "listenerContainer", container);
        return consumer;
    }
}
