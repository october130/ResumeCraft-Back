package com.example.myself_resume_analyzer.ai.service.impl;

import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.service.AiChatModelFactory;
import com.example.myself_resume_analyzer.ai.service.AiModelBundle;
import com.example.myself_resume_analyzer.ai.service.AiModelService;
import com.example.myself_resume_analyzer.agent.tool.LimitedToolCallback;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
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
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiChatServiceImplGuardTest {

    @Test
    void transientFailureAfterToolStartedDoesNotFallbackReplay() {
        Fixture f = new Fixture();
        AiProvider p1 = provider(1L), p2 = provider(2L);
        AiModel m1 = model(11L), m2 = model(22L);
        when(f.aiModelService.resolveChatCandidates(null, true, false))
                .thenReturn(List.of(new AiModelBundle(p1, m1), new AiModelBundle(p2, m2)));
        ScriptedChatModel primary = new ScriptedChatModel(
                toolCallResponse("call-1", "get_my_resume"),
                new TransientAiException("primary broken after tool"));
        ChatModel fallback = mock(ChatModel.class);
        when(f.chatModelFactory.getChatModel(p1, m1)).thenReturn(primary);
        when(f.chatModelFactory.getChatModel(p2, m2)).thenReturn(fallback);
        CountingToolCallback delegate = new CountingToolCallback("get_my_resume", "data");
        ToolCallback callbacks = LimitedToolCallback.wrap(List.of(delegate), 2, null, true).get(0);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> f.service.chatWithTools(null, "sys", List.of(new UserMessage("hi")),
                        List.of(callbacks), Map.of("userId", 1L)));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
        assertEquals(1, delegate.invocationCount.get());
        verify(f.chatModelFactory, never()).getChatModel(p2, m2);
    }

    @Test
    void transientFailureBeforeToolFallsBackNormally() {
        Fixture f = new Fixture();
        AiProvider p1 = provider(1L), p2 = provider(2L);
        AiModel m1 = model(11L), m2 = model(22L);
        when(f.aiModelService.resolveChatCandidates(null, true, false))
                .thenReturn(List.of(new AiModelBundle(p1, m1), new AiModelBundle(p2, m2)));
        ScriptedChatModel primary = new ScriptedChatModel(new TransientAiException("primary down"));
        ScriptedChatModel fallback = new ScriptedChatModel(textResponse("fallback answer"));
        when(f.chatModelFactory.getChatModel(p1, m1)).thenReturn(primary);
        when(f.chatModelFactory.getChatModel(p2, m2)).thenReturn(fallback);

        String answer = f.service.chatWithTools(null, "sys", List.of(new UserMessage("hi")),
                List.of(new CountingToolCallback("get_my_resume", "data")), Map.of("userId", 1L));

        assertEquals("fallback answer", answer);
    }

    @Test
    void streamingEmitsRealIncrementalChunks() {
        Fixture f = new Fixture();
        AiProvider p1 = provider(1L);
        AiModel m1 = model(11L);
        when(f.aiModelService.resolveChatCandidates(null, true, true))
                .thenReturn(List.of(new AiModelBundle(p1, m1)));
        StreamingChatModel model = new StreamingChatModel(List.of(textResponse("你"), textResponse("好")));
        when(f.chatModelFactory.getChatModel(p1, m1)).thenReturn(model);

        List<String> deltas = new ArrayList<>();
        String answer = f.service.streamWithTools(null, "sys", List.of(new UserMessage("hi")),
                List.of(new CountingToolCallback("get_my_resume", "data")), Map.of("userId", 1L), deltas::add);

        assertEquals(List.of("你", "好"), deltas);
        assertEquals("你好", answer);
    }

    @Test
    void streamingDoesNotFallbackAfterDeltaEmitted() {
        Fixture f = new Fixture();
        AiProvider p1 = provider(1L), p2 = provider(2L);
        AiModel m1 = model(11L), m2 = model(22L);
        when(f.aiModelService.resolveChatCandidates(null, true, true))
                .thenReturn(List.of(new AiModelBundle(p1, m1), new AiModelBundle(p2, m2)));
        StreamingChatModel primary = new StreamingChatModel(List.of(textResponse("部分")), new TransientAiException("broken mid-stream"));
        ChatModel fallback = mock(ChatModel.class);
        when(f.chatModelFactory.getChatModel(p1, m1)).thenReturn(primary);
        when(f.chatModelFactory.getChatModel(p2, m2)).thenReturn(fallback);

        List<String> deltas = new ArrayList<>();
        BusinessException ex = assertThrows(BusinessException.class,
                () -> f.service.streamWithTools(null, "sys", List.of(new UserMessage("hi")),
                        List.of(new CountingToolCallback("get_my_resume", "data")), Map.of("userId", 1L), deltas::add));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
        assertEquals(List.of("部分"), deltas);
        verify(f.chatModelFactory, never()).getChatModel(p2, m2);
    }

    @Test
    void toolLimitForcesFinalAnswerWithoutToolsAndExecutesOnlyBudgetedCalls() {
        Fixture f = new Fixture();
        f.maxToolCalls(1);
        AiProvider p1 = provider(1L);
        AiModel m1 = model(11L);
        when(f.aiModelService.resolveChatCandidates(null, true, false))
                .thenReturn(List.of(new AiModelBundle(p1, m1)));
        ScriptedChatModel model = new ScriptedChatModel(
                toolCallsResponse(
                        new AssistantMessage.ToolCall("c1", "function", "get_my_resume", "{}"),
                        new AssistantMessage.ToolCall("c2", "function", "list_my_resumes", "{}")),
                textResponse("final from existing data"));
        when(f.chatModelFactory.getChatModel(p1, m1)).thenReturn(model);
        CountingToolCallback tool1 = new CountingToolCallback("get_my_resume", "data1");
        CountingToolCallback tool2 = new CountingToolCallback("list_my_resumes", "data2");
        List<ToolCallback> callbacks = LimitedToolCallback.wrap(List.of(tool1, tool2), 1, null, true);

        String answer = f.service.chatWithTools(null, "sys", List.of(new UserMessage("hi")), callbacks, Map.of("userId", 1L));

        assertEquals("final from existing data", answer);
        assertEquals(1, tool1.invocationCount.get());
        assertEquals(0, tool2.invocationCount.get(), "second tool call in same round must not execute over budget");
        assertEquals(2, model.prompts.size());
        Prompt second = model.prompts.get(1);
        assertTrue(second.getOptions() instanceof org.springframework.ai.openai.OpenAiChatOptions opts
                && (opts.getToolCallbacks() == null || opts.getToolCallbacks().isEmpty()),
                "final round after exhausted budget must not offer tools");
        boolean hasInstruction = second.getInstructions().stream()
                .anyMatch(m -> m instanceof UserMessage um && um.getText().contains("工具调用次数已用完"));
        assertTrue(hasInstruction, "final round must include instruction to answer without tools");
        ToolResponseMessage responseMessage = second.getInstructions().stream()
                .filter(ToolResponseMessage.class::isInstance).map(ToolResponseMessage.class::cast)
                .findFirst().orElseThrow();
        assertEquals(2, responseMessage.getResponses().size());
        assertTrue(responseMessage.getResponses().get(1).responseData().contains("上限"));
    }

    @Test
    void modelInsistingOnToolsAfterDisabledTerminatesWithError() {
        Fixture f = new Fixture();
        f.maxToolCalls(1);
        AiProvider p1 = provider(1L);
        AiModel m1 = model(11L);
        when(f.aiModelService.resolveChatCandidates(null, true, false))
                .thenReturn(List.of(new AiModelBundle(p1, m1)));
        ScriptedChatModel model = new ScriptedChatModel(
                toolCallResponse("c1", "get_my_resume"),
                toolCallResponse("c2", "get_my_resume"));
        when(f.chatModelFactory.getChatModel(p1, m1)).thenReturn(model);
        List<ToolCallback> callbacks = LimitedToolCallback.wrap(
                List.of(new CountingToolCallback("get_my_resume", "data1")), 1, null, true);

        BusinessException ex = assertThrows(BusinessException.class,
                () -> f.service.chatWithTools(null, "sys", List.of(new UserMessage("hi")), callbacks, Map.of("userId", 1L)));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
        assertEquals(2, model.prompts.size(), "loop must stop after bounded rounds");
    }

    private static AiProvider provider(Long id) {
        AiProvider p = new AiProvider();
        p.setId(id);
        p.setProviderCode("p" + id);
        p.setProviderName("p" + id);
        return p;
    }

    private static AiModel model(Long id) {
        AiModel m = new AiModel();
        m.setId(id);
        m.setModelName("m" + id);
        m.setSupportsTool(1);
        m.setSupportsStream(1);
        return m;
    }

    private static ChatResponse toolCallResponse(String id, String toolName) {
        return toolCallsResponse(new AssistantMessage.ToolCall(id, "function", toolName, "{}"));
    }

    private static ChatResponse toolCallsResponse(AssistantMessage.ToolCall... calls) {
        AssistantMessage message = AssistantMessage.builder().content("").toolCalls(List.of(calls)).build();
        return new ChatResponse(List.of(new Generation(message)));
    }

    private static ChatResponse textResponse(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    private static final class Fixture {
        final AiModelService aiModelService = mock(AiModelService.class);
        final AiChatModelFactory chatModelFactory = mock(AiChatModelFactory.class);
        final AiChatServiceImpl service = new AiChatServiceImpl();
        int maxToolCalls = 6;

        Fixture() {
            ReflectionTestUtils.setField(service, "aiModelService", aiModelService);
            ReflectionTestUtils.setField(service, "chatModelFactory", chatModelFactory);
            ReflectionTestUtils.setField(service, "maxToolCalls", maxToolCalls);
        }

        void maxToolCalls(int n) {
            ReflectionTestUtils.setField(service, "maxToolCalls", n);
        }
    }

    private static final class ScriptedChatModel implements ChatModel {
        private final Deque<Object> script = new ArrayDeque<>();
        final List<Prompt> prompts = new ArrayList<>();

        ScriptedChatModel(Object... steps) {
            script.addAll(List.of(steps));
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            prompts.add(prompt);
            Object next = script.pollFirst();
            if (next == null) throw new AssertionError("script exhausted");
            if (next instanceof RuntimeException e) throw e;
            return (ChatResponse) next;
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            return Flux.error(new UnsupportedOperationException("stream not used"));
        }
    }

    private static final class StreamingChatModel implements ChatModel {
        private final List<ChatResponse> chunks;
        private final RuntimeException error;

        StreamingChatModel(List<ChatResponse> chunks) {
            this(chunks, null);
        }

        StreamingChatModel(List<ChatResponse> chunks, RuntimeException error) {
            this.chunks = chunks;
            this.error = error;
        }

        @Override
        public ChatResponse call(Prompt prompt) {
            throw new UnsupportedOperationException("call not used");
        }

        @Override
        public Flux<ChatResponse> stream(Prompt prompt) {
            Flux<ChatResponse> flux = Flux.fromIterable(chunks);
            return error == null ? flux : flux.concatWith(Flux.error(error));
        }
    }

    private static final class CountingToolCallback implements ToolCallback {
        private final ToolDefinition definition;
        private final String result;
        final AtomicInteger invocationCount = new AtomicInteger();

        CountingToolCallback(String name, String result) {
            this.definition = DefaultToolDefinition.builder().name(name).description(name).inputSchema("{}").build();
            this.result = result;
        }

        @Override public ToolDefinition getToolDefinition() { return definition; }
        @Override public String call(String toolInput) { invocationCount.incrementAndGet(); return result; }
    }
}
