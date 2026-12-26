package com.example.myself_resume_analyzer.interview.service.impl;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import com.example.myself_resume_analyzer.common.config.RedisStreamConfig;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.connection.stream.StreamRecords;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.util.HashMap;
import java.util.Map;

/**
 * 面试评估任务生产者。
 * 负责把 sessionId 投递到 Redis Stream，由消费者异步处理。
 */
@Service
@Slf4j
public class InterviewEvaluationStreamProducer {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private JdbcTemplate jdbc;

    @Scheduled(fixedDelay = 5000)
    public void dispatchDue() {
        var due = jdbc.queryForList("SELECT session_id FROM interview_session WHERE status = 'COMPLETED' "
                + "AND evaluate_dispatch_at <= NOW() ORDER BY evaluate_dispatch_at LIMIT 64", String.class);
        for (String id : due) {
            int claimed = jdbc.update("UPDATE interview_session SET evaluate_dispatch_at = DATE_ADD(NOW(), INTERVAL 5 MINUTE) "
                    + "WHERE session_id = ? AND evaluate_dispatch_at <= NOW()", id);
            if (claimed == 0) continue;
            try {
                sendEvaluationTask(id);
            } catch (RuntimeException ex) {
                log.warn("评估投递待重试 sessionId={}", id, ex);
            }
        }
    }

    public void sendEvaluationTask(String sessionId) {
        Map<String, String> message = new HashMap<>();
        message.put("sessionId", sessionId);

        stringRedisTemplate.opsForStream().add(
                StreamRecords.newRecord()
                        .ofMap(message)
                        .withStreamKey(RedisStreamConfig.INTERVIEW_STREAM_KEY)
        );

        log.info("面试评估任务已投递到 Stream: sessionId={}", sessionId);
    }
}
