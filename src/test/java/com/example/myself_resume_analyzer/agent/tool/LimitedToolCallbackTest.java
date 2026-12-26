package com.example.myself_resume_analyzer.agent.tool;

import com.example.myself_resume_analyzer.ai.tool.ToolCallLimitExceededException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;

import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LimitedToolCallbackTest {

    @Test
    void strictModeThrowsAfterBudgetExceeded() {
        FakeToolCallback delegate = new FakeToolCallback("get_my_resume", "ok");
        List<ToolCallback> wrapped = LimitedToolCallback.wrap(List.of(delegate), 1, null, true);
        ToolCallback callback = wrapped.get(0);

        assertEquals("ok", callback.call("{}"));
        assertThrows(ToolCallLimitExceededException.class, () -> callback.call("{}"));
        assertEquals(1, delegate.invocationCount.get());
    }

    @Test
    void softModeReturnsLimitJsonAfterBudgetExceeded() {
        FakeToolCallback delegate = new FakeToolCallback("list_my_resumes", "ok");
        List<ToolCallback> wrapped = LimitedToolCallback.wrap(List.of(delegate), 1, null, false);
        ToolCallback callback = wrapped.get(0);

        assertEquals("ok", callback.call("{}"));
        String second = callback.call("{}");
        assertTrue(second.contains("上限"));
        assertEquals(1, delegate.invocationCount.get());
    }

    @Test
    void budgetIsSharedAcrossCallbacks() {
        FakeToolCallback first = new FakeToolCallback("tool_a", "a");
        FakeToolCallback second = new FakeToolCallback("tool_b", "b");
        List<ToolCallback> wrapped = LimitedToolCallback.wrap(List.of(first, second), 1, null, true);

        assertEquals("a", wrapped.get(0).call("{}"));
        assertThrows(ToolCallLimitExceededException.class, () -> wrapped.get(1).call("{}"));
        assertEquals(0, second.invocationCount.get());
    }

    @Test
    void resetBudgetRestoresBudgetForNextAttempt() {
        FakeToolCallback delegate = new FakeToolCallback("get_my_resume", "ok");
        List<ToolCallback> wrapped = LimitedToolCallback.wrap(List.of(delegate), 1, null, true);
        ToolCallback callback = wrapped.get(0);

        assertEquals("ok", callback.call("{}"));
        assertThrows(ToolCallLimitExceededException.class, () -> callback.call("{}"));

        ((LimitedToolCallback) callback).resetBudget();
        assertEquals("ok", callback.call("{}"));
        assertEquals(2, delegate.invocationCount.get());
    }

    @Test
    void toolContextIsForwardedToDelegate() {
        FakeToolCallback delegate = new FakeToolCallback("get_my_resume", "ok");
        List<ToolCallback> wrapped = LimitedToolCallback.wrap(List.of(delegate), 2);
        ToolContext context = new ToolContext(Map.of("userId", 42L));

        wrapped.get(0).call("{}", context);

        assertEquals(42L, delegate.lastContext.get().getContext().get("userId"));
    }

    private static class FakeToolCallback implements ToolCallback {
        private final ToolDefinition definition;
        private final String result;
        private final AtomicInteger invocationCount = new AtomicInteger();
        private final AtomicReference<ToolContext> lastContext = new AtomicReference<>();

        private FakeToolCallback(String name, String result) {
            this.definition = DefaultToolDefinition.builder()
                    .name(name)
                    .description(name)
                    .inputSchema("{}")
                    .build();
            this.result = result;
        }

        @Override
        public ToolDefinition getToolDefinition() {
            return definition;
        }

        @Override
        public String call(String toolInput) {
            invocationCount.incrementAndGet();
            return result;
        }

        @Override
        public String call(String toolInput, ToolContext toolContext) {
            invocationCount.incrementAndGet();
            lastContext.set(toolContext);
            return result;
        }
    }
}
