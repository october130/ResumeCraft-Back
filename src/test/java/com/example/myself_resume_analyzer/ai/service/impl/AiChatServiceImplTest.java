package com.example.myself_resume_analyzer.ai.service.impl;

import com.example.myself_resume_analyzer.agent.tool.LimitedToolCallback;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.service.AiChatModelFactory;
import com.example.myself_resume_analyzer.ai.service.AiModelBundle;
import com.example.myself_resume_analyzer.ai.service.AiModelService;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.definition.DefaultToolDefinition;
import org.springframework.ai.tool.definition.ToolDefinition;
import org.springframework.test.util.ReflectionTestUtils;
import reactor.core.publisher.Flux;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 适配新行为（已执行工具后不再降级重放，且候选解析带能力参数）的原测试替身。
 */
class AiChatServiceImplTest {

    @Test
    void toolStartedThenTransientFailureDoesNotReplayOnFallback() {
        AiModelService aiModelService = mock(AiModelService.class);
        AiChatModelFactory chatModelFactory = mock(AiChatModelFactory.class);
        AiChatServiceImpl service = new AiChatServiceImpl();
        ReflectionTestUtils.setField(service, "aiModelService", aiModelService);
        ReflectionTestUtils.setField(service, "chatModelFactory", chatModelFactory);
        ReflectionTestUtils.setField(service, "maxToolCalls", 1);

        AiProvider provider1 = provider(1L, "p1");
        AiModel model1 = model(11L, "m1");
        AiProvider provider2 = provider(2L, "p2");
        AiModel model2 = model(22L, "m2");
        when(aiModelService.resolveChatCandidates(null, true, false))
                .thenReturn(List.of(new AiModelBundle(provider1, model1), new AiModelBundle(provider2, model2)));

        ScriptedChatModel primary = new ScriptedChatModel(
                toolCallResponse("call-1", "get_my_resume"),
                new TransientAiException("primary unavailable"));
        ChatModel fallback = mock(ChatModel.class);
        when(chatModelFactory.getChatModel(provider1, model1)).thenReturn(primary);
        when(chatModelFactory.getChatModel(provider2, model2)).thenReturn(fallback);

        CountingToolCallback delegate = new CountingToolCallback("get_my_resume", "resume-data");
        List<ToolCallback> callbacks = LimitedToolCallback.wrap(List.of(delegate), 1, null, true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> service.chatWithTools(null, "system prompt",
                        List.of(new UserMessage("帮我看下简历")), callbacks, Map.of("userId", 1L)));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
        assertEquals(1, delegate.invocationCount.get());
        verify(chatModelFactory, never()).getChatModel(provider2, model2);
    }

    private static AiProvider provider(Long id, String code) {
        AiProvider provider = new AiProvider();
        provider.setId(id);
        provider.setProviderCode(code);
        provider.setProviderName(code);
        return provider;
    }

    private static AiModel model(Long id, String name) {
        AiModel model = new AiModel();
        model.setId(id);
        model.setModelName(name);
        model.setSupportsTool(1);
        return model;
    }

    private static ChatResponse toolCallResponse(String id, String toolName) {
        AssistantMessage message = AssistantMessage.builder()
                .content("")
                .toolCalls(List.of(new AssistantMessage.ToolCall(id, "function", toolName, "{}")))
                .build();
        return new ChatResponse(List.of(new Generation(message)));
    }

    private static final class ScriptedChatModel implements ChatModel {
        private final Deque<Object> script = new ArrayDeque<>();

        private ScriptedChatModel(Object... steps) {
            script.addAll(List.of(steps));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            Object next = script.pollFirst();
            if (next == null) throw new AssertionError("script exhausted");
            if (next instanceof RuntimeException e) throw e;
            return (ChatResponse) next;
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.error(new UnsupportedOperationException("stream not used in this test"));
        }
    }

    private static final class CountingToolCallback implements ToolCallback {
        private final ToolDefinition definition;
        private final String result;
        final AtomicInteger invocationCount = new AtomicInteger();

        private CountingToolCallback(String name, String result) {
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
    }
}
