package com.example.myself_resume_analyzer.agent.tool;

import com.example.myself_resume_analyzer.ai.tool.ToolCallLimitExceededException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class LimitedToolCallbackAuditTest {

    private static final ToolContext CTX = new ToolContext(Map.of("userId", 7L, "conversationId", "conv-12345678"));

    @Test
    void reanalyzeToolDistinguishesSubmittedNotSubmittedAndUnknownOutcome() {
        assertReanalyzeStatus("{\"success\":true}", "submitted");
        assertReanalyzeStatus("{\"success\":false}", "not_submitted");
        assertReanalyzeStatus("not-json", "outcome_unknown");
    }

    private void assertReanalyzeStatus(String toolResult, String expectedStatus) {
        AgentToolGuard guard = mock(AgentToolGuard.class);
        when(guard.acquireUserToolQuota(7L)).thenReturn(true);
        ToolCallback wrapped = LimitedToolCallback.wrap(
                List.of(new FakeTool("reanalyze_my_resume", toolResult)), 2, guard, true).get(0);

        wrapped.call("{\"resumeId\":1}", CTX);

        ArgumentCaptor<String> status = ArgumentCaptor.forClass(String.class);
        verify(guard).record(eq(7L), eq("conv-12345678"), eq("reanalyze_my_resume"),
                eq("{\"resumeId\":1}"), anyLong(), status.capture(), isNull());
        assertEquals(expectedStatus, status.getValue());
    }

    @Test
    void normalToolRecordsSuccessAndParameterSummary() {
        AgentToolGuard guard = mock(AgentToolGuard.class);
        when(guard.acquireUserToolQuota(7L)).thenReturn(true);
        ToolCallback wrapped = LimitedToolCallback.wrap(
                List.of(new FakeTool("get_my_resume", "{\"hasResume\":true}")), 2, guard, true).get(0);

        wrapped.call("{\"resumeId\":\"1\"}", CTX);

        verify(guard).record(eq(7L), eq("conv-12345678"), eq("get_my_resume"),
                eq("{\"resumeId\":\"1\"}"), anyLong(), eq("success"), isNull());
    }

    @Test
    void thrownToolErrorRecordsErrorAndPropagates() {
        AgentToolGuard guard = mock(AgentToolGuard.class);
        when(guard.acquireUserToolQuota(7L)).thenReturn(true);
        ToolCallback wrapped = LimitedToolCallback.wrap(
                List.of(new ThrowingTool("get_my_resume")), 2, guard, true).get(0);

        assertThrows(IllegalStateException.class, () -> wrapped.call("{}", CTX));
        verify(guard).record(eq(7L), eq("conv-12345678"), eq("get_my_resume"),
                eq("{}"), anyLong(), eq("error"), eq("IllegalStateException"));
    }

    @Test
    void rateLimitedAndLimitExceededAreAudited() {
        AgentToolGuard guard = mock(AgentToolGuard.class);
        when(guard.acquireUserToolQuota(7L)).thenReturn(false);
        FakeTool delegate = new FakeTool("get_my_resume", "ok");
        ToolCallback wrapped = LimitedToolCallback.wrap(List.of(delegate), 2, guard, true).get(0);

        String rateLimited = wrapped.call("{}", CTX);
        assertEquals(0, delegate.calls.get());
        verify(guard).record(eq(7L), eq("conv-12345678"), eq("get_my_resume"),
                eq("{}"), eq(0L), eq("rate_limited"), any());
    }

    @Test
    void limitExceededAuditedAndThrownInStrictMode() {
        AgentToolGuard guard = mock(AgentToolGuard.class);
        when(guard.acquireUserToolQuota(7L)).thenReturn(true);
        ToolCallback wrapped = LimitedToolCallback.wrap(
                List.of(new FakeTool("get_my_resume", "ok")), 1, guard, true).get(0);
        wrapped.call("{}", CTX);

        assertThrows(ToolCallLimitExceededException.class, () -> wrapped.call("{}", CTX));
        verify(guard).record(eq(7L), eq("conv-12345678"), eq("get_my_resume"),
                eq("{}"), eq(0L), eq("limit_exceeded"), any());
        verify(guard, never()).record(eq(7L), eq("conv-12345678"), eq("get_my_resume"),
                eq("{}"), anyLong(), eq("error"), any());
    }

    private static class FakeTool implements ToolCallback {
        private final ToolDefinition definition;
        private final String result;
        private final java.util.concurrent.atomic.AtomicInteger calls = new java.util.concurrent.atomic.AtomicInteger();

        FakeTool(String name, String result) {
            this.definition = DefaultToolDefinition.builder().name(name).description(name).inputSchema("{}").build();
            this.result = result;
        }

        @Override public ToolDefinition getToolDefinition() { return definition; }
        @Override public String call(String toolInput) { calls.incrementAndGet(); return result; }
    }

    private static final class ThrowingTool implements ToolCallback {
        private final ToolDefinition definition;
        private ThrowingTool(String name) {
            this.definition = DefaultToolDefinition.builder().name(name).description(name).inputSchema("{}").build();
        }
        @Override public ToolDefinition getToolDefinition() { return definition; }
        @Override public String call(String toolInput) { throw new IllegalStateException("boom"); }
    }
}
