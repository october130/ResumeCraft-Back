package com.example.myself_resume_analyzer.agent.tool;

import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;

/**
 * Agent 工具调用的统一防护：用户级频率限制 + 审计日志。
 *
 * <p>审计日志输出到独立 logger（AGENT_AUDIT），只记录工具名、耗时、结果与参数摘要，
 * 不记录简历正文等敏感全文；Redis 异常时限流降级放行，不阻断主流程。</p>
 */
@Slf4j
@Component
public class AgentToolGuard {

    private static final Logger AUDIT = LoggerFactory.getLogger("AGENT_AUDIT");
    private static final String RATE_KEY_PREFIX = "agent:tool:rate:";
    private static final int MAX_INPUT_SUMMARY_LENGTH = 120;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Value("${agent.chat.max-tool-calls-per-minute:30}")
    private int maxToolCallsPerMinute;

    /**
     * 用户级工具调用配额：每分钟最多 maxToolCallsPerMinute 次工具执行。
     */
    public boolean acquireUserToolQuota(Long userId) {
        if (userId == null) {
            return true;
        }
        try {
            long minuteBucket = System.currentTimeMillis() / 60_000L;
            String key = RATE_KEY_PREFIX + userId + ":" + minuteBucket;
            Long count = stringRedisTemplate.opsForValue().increment(key);
            if (count != null && count == 1L) {
                stringRedisTemplate.expire(key, Duration.ofMinutes(2));
            }
            return count == null || count <= Math.max(1, maxToolCallsPerMinute);
        } catch (Exception e) {
            log.warn("Agent 工具限流检查失败，降级放行, userId={}", userId, e);
            return true;
        }
    }

    /**
     * 记录一次工具调用审计日志。
     *
     * @param status success / error / rate_limited / limit_exceeded
     */
    public void record(Long userId, String conversationId, String toolName,
                       String input, long durationMs, String status, String detail) {
        AUDIT.info("agent_tool_audit userId={} conversationId={} tool={} durationMs={} status={} inputSummary={} detail={}",
                userId, conversationId, toolName, durationMs, status, summarizeInput(input), detail);
    }

    private String summarizeInput(String input) {
        if (input == null) {
            return "";
        }
        String compact = input.replaceAll("\\s+", " ").trim();
        if (compact.length() <= MAX_INPUT_SUMMARY_LENGTH) {
            return compact;
        }
        return compact.substring(0, MAX_INPUT_SUMMARY_LENGTH) + "...";
    }
}
