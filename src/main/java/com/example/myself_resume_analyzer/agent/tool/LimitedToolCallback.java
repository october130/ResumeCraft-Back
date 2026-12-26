package com.example.myself_resume_analyzer.agent.tool;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.myself_resume_analyzer.ai.tool.ResettableToolCallbackBudget;
import com.example.myself_resume_analyzer.ai.tool.ToolCallLimitExceededException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.ai.tool.metadata.ToolMetadata;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * 单次请求内共享的工具调用预算，同时负责用户级限流与审计。
 *
 * <p>strict 模式（非流式手动工具循环）下超限抛出 {@link ToolCallLimitExceededException}，
 * 由调用方捕获并结束工具循环；soft 模式（流式内部工具执行）下返回错误 JSON 提示模型直接回答。</p>
 */
@Slf4j
public class LimitedToolCallback implements ToolCallback, ResettableToolCallbackBudget {

    /** ToolContext 中的会话 ID key，仅在本项目内部使用，不会发送给模型。 */
    public static final String CONVERSATION_ID_KEY = "conversationId";

    private final ToolCallback delegate;
    private final AtomicInteger usedCount;
    private final int maxCalls;
    private final AgentToolGuard guard;
    private final boolean strict;

    private LimitedToolCallback(ToolCallback delegate, AtomicInteger usedCount, int maxCalls,
                                AgentToolGuard guard, boolean strict) {
        this.delegate = delegate;
        this.usedCount = usedCount;
        this.maxCalls = maxCalls;
        this.guard = guard;
        this.strict = strict;
    }

    public static List<ToolCallback> wrap(List<ToolCallback> callbacks, int maxCalls) {
        return wrap(callbacks, maxCalls, null, true);
    }

    public static List<ToolCallback> wrap(List<ToolCallback> callbacks, int maxCalls,
                                          AgentToolGuard guard, boolean strict) {
        int safeMax = Math.max(1, maxCalls);
        AtomicInteger sharedCounter = new AtomicInteger(0);
        return callbacks.stream()
                .map(callback -> (ToolCallback) new LimitedToolCallback(callback, sharedCounter, safeMax, guard, strict))
                .toList();
    }

    @Override
    public void resetBudget() {
        usedCount.set(0);
    }

    @Override
    public ToolDefinition getToolDefinition() {
        return delegate.getToolDefinition();
    }

    @Override
    public ToolMetadata getToolMetadata() {
        return delegate.getToolMetadata();
    }

    @Override
    public String call(String toolInput) {
        return invoke(toolInput, null);
    }

    @Override
    public String call(String toolInput, ToolContext toolContext) {
        return invoke(toolInput, toolContext);
    }

    private String invoke(String toolInput, ToolContext toolContext) {
        int count = usedCount.incrementAndGet();
        String toolName = delegate.getToolDefinition().name();
        Long userId = extractUserId(toolContext);
        String conversationId = extractConversationId(toolContext);

        if (count > maxCalls) {
            log.warn("Agent 工具调用次数超限, tool={}, maxCalls={}, userId={}", toolName, maxCalls, userId);
            record(userId, conversationId, toolName, toolInput, 0, "limit_exceeded", "maxCalls=" + maxCalls);
            if (strict) {
                throw new ToolCallLimitExceededException("工具调用次数已达上限（" + maxCalls + " 次）");
            }
            return limitMessage();
        }

        if (guard != null && userId != null && !guard.acquireUserToolQuota(userId)) {
            log.warn("Agent 工具调用触发用户级限流, userId={}, tool={}", userId, toolName);
            record(userId, conversationId, toolName, toolInput, 0, "rate_limited", "user tool quota exceeded");
            return "{\"error\":\"工具调用过于频繁，请稍后再试或减少工具调用\"}";
        }

        long start = System.currentTimeMillis();
        try {
            String result = invokeDelegate(toolInput, toolContext);
            record(userId, conversationId, toolName, toolInput,
                    System.currentTimeMillis() - start, auditStatus(toolName, result), null);
            log.debug("Agent 工具调用 {}/{}: {}", count, maxCalls, toolName);
            return result;
        } catch (RuntimeException e) {
            record(userId, conversationId, toolName, toolInput,
                    System.currentTimeMillis() - start, "error", e.getClass().getSimpleName());
            throw e;
        }
    }

    private static final ObjectMapper JSON = new ObjectMapper();

    private String auditStatus(String name, String result) {
        if (!"reanalyze_my_resume".equals(name)) return "success";
        try {
            return JSON.readTree(result).path("success").asBoolean(false) ? "submitted" : "not_submitted";
        } catch (Exception ex) {
            return "outcome_unknown";
        }
    }

    private String invokeDelegate(String toolInput, ToolContext toolContext) {
        if (toolContext == null) {
            return delegate.call(toolInput);
        }
        return delegate.call(toolInput, toolContext);
    }

    private void record(Long userId, String conversationId, String toolName,
                        String toolInput, long durationMs, String status, String detail) {
        if (guard != null) {
            guard.record(userId, conversationId, toolName, toolInput, durationMs, status, detail);
        }
    }

    private String limitMessage() {
        return "{\"error\":\"单次对话工具调用次数已达上限（" + maxCalls
                + " 次），请直接根据已获取的信息回答用户\"}";
    }

    private Long extractUserId(ToolContext toolContext) {
        Object value = contextValue(toolContext, ResumeTools.USER_ID_KEY);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private String extractConversationId(ToolContext toolContext) {
        Object value = contextValue(toolContext, CONVERSATION_ID_KEY);
        return value == null ? null : String.valueOf(value);
    }

    private Object contextValue(ToolContext toolContext, String key) {
        if (toolContext == null) {
            return null;
        }
        Map<String, Object> context = toolContext.getContext();
        return context == null ? null : context.get(key);
    }
}
