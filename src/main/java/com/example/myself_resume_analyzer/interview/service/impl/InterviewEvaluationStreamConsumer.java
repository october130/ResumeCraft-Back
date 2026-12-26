package com.example.myself_resume_analyzer.interview.service.impl;

import org.springframework.data.domain.Range;
import java.time.Duration;
import java.util.UUID;
import org.springframework.scheduling.annotation.Scheduled;
import com.example.myself_resume_analyzer.common.config.RedisStreamConfig;
import com.example.myself_resume_analyzer.interview.service.InterviewEvaluationStreamService;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.Consumer;
import org.springframework.data.redis.connection.stream.MapRecord;
import org.springframework.data.redis.connection.stream.ReadOffset;
import org.springframework.data.redis.connection.stream.StreamOffset;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.stream.StreamMessageListenerContainer;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;

/**
 * 面试评估任务消费者。
 * 监听 Redis Stream，收到 sessionId 后调用评估服务，成功后 ACK。
 */
@Service
@Slf4j
public class InterviewEvaluationStreamConsumer {

    private static final String CONSUMER_NAME = UUID.randomUUID().toString();

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private InterviewEvaluationStreamService evaluationStreamService;

    @Resource
    private StreamMessageListenerContainer<String, MapRecord<String, String, String>> listenerContainer;

    @PostConstruct
    public void init() {
        createGroupIfNotExists();
        registerListener();
    }

    private void createGroupIfNotExists() {
        try {
            // MKSTREAM: stream 不存在时自动创建，避免首次启动建组失败
            stringRedisTemplate.execute((RedisCallback<String>) connection ->
                    connection.streamCommands().xGroupCreate(
                            RedisStreamConfig.INTERVIEW_STREAM_KEY.getBytes(StandardCharsets.UTF_8),
                            RedisStreamConfig.INTERVIEW_GROUP_NAME,
                            ReadOffset.from("0"),
                            true
                    )
            );
            log.info("消费者组创建成功: {}", RedisStreamConfig.INTERVIEW_GROUP_NAME);
        } catch (Exception e) {
            String message = e.getMessage();
            if (message != null && message.contains("BUSYGROUP")) {
                log.info("消费者组已存在，跳过: {}", RedisStreamConfig.INTERVIEW_GROUP_NAME);
            } else {
                log.error("消费者组创建失败", e);
            }
        }
    }

    private void registerListener() {
        listenerContainer.receive(
                Consumer.from(RedisStreamConfig.INTERVIEW_GROUP_NAME, CONSUMER_NAME),
                StreamOffset.create(RedisStreamConfig.INTERVIEW_STREAM_KEY, ReadOffset.lastConsumed()),
                this::onMessage
        );
        log.info("消费者已注册，监听: {}", RedisStreamConfig.INTERVIEW_STREAM_KEY);
    }

    private String pendingCursor;

    @Scheduled(fixedDelay = 30000)
    public void recoverPending() {
        var ops = stringRedisTemplate.<String, String>opsForStream();
        String stream = RedisStreamConfig.INTERVIEW_STREAM_KEY;
        String group = RedisStreamConfig.INTERVIEW_GROUP_NAME;
        Range<String> range = pendingCursor == null
                ? Range.unbounded()
                : Range.of(Range.Bound.exclusive(pendingCursor),
                        Range.Bound.unbounded());
        var pending = ops.pending(stream, group, range, 64);
        if (pending == null || pending.isEmpty()) {
            pendingCursor = null;
            return;
        }
        for (var entry : pending) {
            pendingCursor = entry.getId().getValue();
            var idle = Duration.ofMinutes(5);
            if (entry.getElapsedTimeSinceLastDelivery().compareTo(idle) >= 0) {
                var records = ops.claim(stream, group, CONSUMER_NAME, idle, entry.getId());
                if (records != null) records.forEach(this::onMessage);
            }
        }
    }

    private void onMessage(MapRecord<String, String, String> record) {
        String sessionId = record.getValue().get("sessionId");
        log.info("收到评估消息: sessionId={}, recordId={}", sessionId, record.getId());

        try {
            evaluationStreamService.evaluate(sessionId);

            stringRedisTemplate.opsForStream().acknowledge(
                    RedisStreamConfig.INTERVIEW_STREAM_KEY,
                    RedisStreamConfig.INTERVIEW_GROUP_NAME,
                    record.getId()
            );
            log.info("评估完成并 ACK: sessionId={}", sessionId);
        } catch (Exception e) {
            // 不 ACK，消息留在 pending list，后续可加重试/人工处理
            log.error("评估失败，未 ACK: sessionId={}, recordId={}", sessionId, record.getId(), e);
        }
    }
}
