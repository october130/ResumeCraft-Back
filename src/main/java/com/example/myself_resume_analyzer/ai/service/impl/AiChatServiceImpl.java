package com.example.myself_resume_analyzer.ai.service.impl;

import com.example.myself_resume_analyzer.ai.service.AiChatModelFactory;
import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.ai.service.AiModelBundle;
import com.example.myself_resume_analyzer.ai.service.AiModelService;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.ai.chat.model.MessageAggregator;
import com.example.myself_resume_analyzer.ai.tool.ToolCallLimitExceededException;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.openai.OpenAiChatOptions;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.reactive.function.client.WebClientRequestException;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

@Slf4j
@Service
public class AiChatServiceImpl implements AiChatService {

    private static final String TOOL_LIMIT_REACHED_JSON =
            "{\"error\":\"单次对话工具调用次数已达上限，请不要再调用工具，直接根据已获取的信息回答用户\"}";
    private static final String TOOL_LIMIT_INSTRUCTION =
            "系统提示：本次请求的工具调用次数已用完，请不要再调用任何工具，直接根据以上已经获取的信息回答用户；信息不足时如实说明。";

    @Resource
    private AiModelService aiModelService;

    @Resource
    private AiChatModelFactory chatModelFactory;

    @Value("${agent.chat.max-tool-calls:6}")
    private int maxToolCalls;

    @Override
    public String chat(String systemPrompt, String userPrompt) {
        return doChat(aiModelService.resolveChatCandidates(null), systemPrompt, userPrompt);
    }

    @Override
    public String chat(Long modelId, String systemPrompt, String userPrompt) {
        return doChat(aiModelService.resolveChatCandidates(modelId), systemPrompt, userPrompt);
    }

    @Override
    public String chatWithTools(String systemPrompt, String userPrompt,
                                List<ToolCallback> toolCallbacks, Map<String, Object> toolContext) {
        return chatWithTools(null, systemPrompt, List.of(new UserMessage(userPrompt)),
                toolCallbacks, toolContext);
    }

    @Override
    public String chatWithTools(Long modelId, String systemPrompt, List<Message> messages,
                                List<ToolCallback> toolCallbacks, Map<String, Object> toolContext) {
        return doChat(aiModelService.resolveChatCandidates(modelId, true, false), systemPrompt, messages,
                toolCallbacks, toolContext);
    }

    @Override
    public String streamWithTools(Long modelId, String systemPrompt, List<Message> messages,
                                  List<ToolCallback> toolCallbacks, Map<String, Object> toolContext,
                                  Consumer<String> onDelta) {
        List<AiModelBundle> candidates = aiModelService.resolveChatCandidates(modelId, true, true);
        AtomicBoolean toolStarted = new AtomicBoolean();
        for (int i = 0; i < candidates.size(); i++) {
            AiModelBundle bundle = candidates.get(i);
            long start = System.currentTimeMillis();
            StringBuilder collected = new StringBuilder();
            try {
                doToolCallLoop(bundle, systemPrompt, messages, toolCallbacks, toolContext,
                        toolStarted, delta -> {
                            collected.append(delta);
                            onDelta.accept(delta);
                        });
                long cost = System.currentTimeMillis() - start;
                if (i > 0) {
                    log.warn("AI 流式调用已降级, provider={}, model={}, cost={}ms",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), cost);
                } else {
                    log.debug("AI 流式调用完成, provider={}, model={}, cost={}ms",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), cost);
                }
                return collected.toString();
            } catch (BusinessException e) {
                boolean emitted = collected.length() > 0;
                if (!emitted && !toolStarted.get() && isConfigFallbackError(e) && i < candidates.size() - 1) {
                    log.warn("AI 流式调用配置不可用，尝试降级, provider={}, model={}, code={}, reason={}",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(),
                            e.getCode(), e.getMessage());
                    continue;
                }
                throw e;
            } catch (Exception e) {
                boolean emitted = collected.length() > 0;
                if (isNonTransient(e)) {
                    log.warn("AI 流式调用失败（不可降级）, provider={}, model={}, reason={}",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), safeMessage(e));
                    throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), safeMessage(e));
                }
                if (!emitted && !toolStarted.get() && isTransient(e)) {
                    log.warn("AI 流式调用失败（可降级）, provider={}, model={}, reason={}",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), safeMessage(e));
                    continue;
                }
                log.warn("AI 流式调用失败, provider={}, model={}",
                        bundle.provider().getProviderCode(), bundle.model().getModelName(), e);
                throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), safeMessage(e));
            }
        }
        throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), "AI 服务暂时不可用，请稍后重试");
    }

    private String doChat(List<AiModelBundle> candidates, String systemPrompt, String userPrompt) {
        return doChat(candidates, systemPrompt, List.of(new UserMessage(userPrompt)), null, null);
    }

    private String doChat(List<AiModelBundle> candidates, String systemPrompt, List<Message> messages,
                          List<ToolCallback> toolCallbacks, Map<String, Object> toolContext) {
        AtomicBoolean toolStarted = new AtomicBoolean();
        for (int i = 0; i < candidates.size(); i++) {
            AiModelBundle bundle = candidates.get(i);
            long start = System.currentTimeMillis();
            try {
                String content = doCall(bundle, systemPrompt, messages, toolCallbacks, toolContext, toolStarted);
                long cost = System.currentTimeMillis() - start;
                if (i > 0) {
                    log.warn("AI 调用已降级, provider={}, model={}, cost={}ms",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), cost);
                } else {
                    log.debug("AI 调用完成, provider={}, model={}, cost={}ms",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), cost);
                }
                return content;
            } catch (BusinessException e) {
                if (isConfigFallbackError(e) && i < candidates.size() - 1) {
                    log.warn("AI 调用配置不可用，尝试降级, provider={}, model={}, code={}, reason={}",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(),
                            e.getCode(), e.getMessage());
                    continue;
                }
                throw e;
            } catch (Exception e) {
                if (isNonTransient(e)) {
                    log.warn("AI 调用失败（不可降级）, provider={}, model={}, reason={}",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), safeMessage(e));
                    throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), safeMessage(e));
                }
                if (!toolStarted.get() && isTransient(e)) {
                    log.warn("AI 调用失败（可降级）, provider={}, model={}, reason={}",
                            bundle.provider().getProviderCode(), bundle.model().getModelName(), safeMessage(e));
                    continue;
                }
                log.warn("AI 调用失败（未知异常）, provider={}, model={}",
                        bundle.provider().getProviderCode(), bundle.model().getModelName(), e);
                throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), safeMessage(e));
            }
        }
        throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), "AI 服务暂时不可用，请稍后重试");
    }

    private String doCall(AiModelBundle bundle, String systemPrompt, List<Message> messages,
                          List<ToolCallback> toolCallbacks, Map<String, Object> toolContext, AtomicBoolean toolStarted) {
        if (toolCallbacks != null && !toolCallbacks.isEmpty()) {
            return doToolCallLoop(bundle, systemPrompt, messages, toolCallbacks, toolContext, toolStarted, null);
        }
        ChatModel chatModel = chatModelFactory.getChatModel(bundle.provider(), bundle.model());
        ChatClient.ChatClientRequestSpec requestSpec = ChatClient.create(chatModel)
                .prompt()
                .system(systemPrompt)
                .messages(messages);
        String content = requestSpec.call().content();
        if (content == null || content.isBlank()) {
            throw new TransientAiException("AI 返回内容为空");
        }
        return content;
    }

    private String doToolCallLoop(AiModelBundle bundle, String systemPrompt, List<Message> messages,
                                  List<ToolCallback> toolCallbacks, Map<String, Object> toolContext,
                                  AtomicBoolean toolStarted, Consumer<String> onDelta) {
        ChatModel chatModel = chatModelFactory.getChatModel(bundle.provider(), bundle.model());
        List<Message> chatMessages = new ArrayList<>();
        chatMessages.add(new SystemMessage(systemPrompt));
        chatMessages.addAll(messages);
        ToolContext springToolContext = new ToolContext(toolContext == null ? Map.of() : toolContext);

        int remainingCalls = Math.max(1, maxToolCalls);
        long maxRounds = (long) remainingCalls + 1;
        boolean toolsDisabled = false;
        for (long round = 0; round < maxRounds; round++) {
            OpenAiChatOptions.Builder options = OpenAiChatOptions.builder()
                    .internalToolExecutionEnabled(false);
            if (!toolsDisabled) {
                if (toolCallbacks != null) options.toolCallbacks(toolCallbacks);
                if (toolContext != null && !toolContext.isEmpty()) {
                    options.toolContext(toolContext);
                }
            }
            Prompt prompt = new Prompt(chatMessages, options.build());
            ChatResponse response;
            if (onDelta == null) {
                response = chatModel.call(prompt);
            } else {
                AtomicReference<ChatResponse> complete = new AtomicReference<>();
                new MessageAggregator().aggregate(chatModel.stream(prompt), complete::set)
                        .doOnNext(chunk -> {
                            if (chunk.getResult() != null) {
                                String delta = chunk.getResult().getOutput().getText();
                                if (delta != null && !delta.isEmpty()) onDelta.accept(delta);
                            }
                        }).blockLast();
                response = complete.get();
            }
            AssistantMessage output = response == null || response.getResult() == null
                    ? null : response.getResult().getOutput();
            if (output == null) {
                throw new TransientAiException("AI 返回内容为空");
            }
            List<AssistantMessage.ToolCall> toolCalls = output.getToolCalls();
            if (toolCalls == null || toolCalls.isEmpty()) {
                String content = output.getText();
                if (content == null || content.isBlank()) {
                    throw new TransientAiException("AI 返回内容为空");
                }
                return content;
            }
            if (toolsDisabled) {
                log.warn("AI 在禁用工具后仍返回工具调用, provider={}, model={}",
                        bundle.provider().getProviderCode(), bundle.model().getModelName());
                throw new TransientAiException("AI 返回内容为空");
            }

            toolStarted.set(true);
            chatMessages.add(output);
            List<ToolResponseMessage.ToolResponse> toolResponses = new ArrayList<>();
            boolean limitReached = false;
            for (AssistantMessage.ToolCall toolCall : toolCalls) {
                String toolResult;
                if (remainingCalls == 0 || limitReached) {
                    limitReached = true;
                    toolResult = TOOL_LIMIT_REACHED_JSON;
                } else {
                    ToolCallback callback = findToolCallback(toolCallbacks, toolCall.name());
                    if (callback == null) {
                        toolResult = "{\"error\":\"工具不存在或不可用\"}";
                    } else {
                        try {
                            remainingCalls--;
                            toolResult = callback.call(toolCall.arguments(), springToolContext);
                        } catch (ToolCallLimitExceededException e) {
                            limitReached = true;
                            toolResult = TOOL_LIMIT_REACHED_JSON;
                        } catch (Exception e) {
                            log.warn("Agent 工具执行异常, tool={}, reason={}", toolCall.name(), safeMessage(e));
                            toolResult = "{\"error\":\"工具执行失败，请告知用户稍后重试\"}";
                        }
                    }
                }
                if (toolResult == null) {
                    toolResult = "";
                }
                toolResponses.add(new ToolResponseMessage.ToolResponse(
                        toolCall.id() == null ? "" : toolCall.id(),
                        toolCall.name() == null ? "" : toolCall.name(),
                        toolResult));
            }
            chatMessages.add(ToolResponseMessage.builder().responses(toolResponses).build());
            if (limitReached || remainingCalls == 0 || round >= maxRounds - 2) {
                chatMessages.add(new UserMessage(TOOL_LIMIT_INSTRUCTION));
                toolsDisabled = true;
            }
        }
        throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(), "AI 服务响应异常，请稍后重试");
    }

    private ToolCallback findToolCallback(List<ToolCallback> callbacks, String name) {
        if (callbacks == null || name == null) {
            return null;
        }
        for (ToolCallback callback : callbacks) {
            if (callback.getToolDefinition() != null && name.equals(callback.getToolDefinition().name())) {
                return callback;
            }
        }
        return null;
    }

    private boolean isConfigFallbackError(BusinessException e) {
        int code = e.getCode();
        return code == ResultCode.AI_KEY_MISSING.getCode()
                || code == ResultCode.AI_CRYPTO_ERROR.getCode()
                || code == ResultCode.AI_PROVIDER_DISABLED.getCode()
                || code == ResultCode.AI_MODEL_DISABLED.getCode();
    }

    private boolean isNonTransient(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof NonTransientAiException || current instanceof IllegalArgumentException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private boolean isTransient(Throwable error) {
        Throwable current = error;
        while (current != null) {
            if (current instanceof TransientAiException
                    || current instanceof ResourceAccessException
                    || current instanceof WebClientRequestException
                    || current instanceof IOException) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    private String safeMessage(Throwable error) {
        String message = error.getMessage();
        if (message == null || message.isBlank()) {
            message = error.getClass().getSimpleName();
        }
        String cleaned = message
                .replaceAll("(?i)bearer\\s+[A-Za-z0-9._\\-]+", "Bearer ****")
                .replaceAll("sk-[A-Za-z0-9._\\-]+", "sk-****");
        return cleaned.length() <= 300 ? cleaned : cleaned.substring(0, 300);
    }
}
