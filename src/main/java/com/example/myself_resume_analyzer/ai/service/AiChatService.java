package com.example.myself_resume_analyzer.ai.service;

import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.tool.ToolCallback;

import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * 业务层统一 AI 调用入口，不依赖具体 Provider。
 */
public interface AiChatService {

    /**
     * 使用全局默认模型，失败时按配置降级。
     */
    String chat(String systemPrompt, String userPrompt);

    /**
     * 使用指定模型，失败不降级。
     */
    String chat(Long modelId, String systemPrompt, String userPrompt);

    /**
     * 使用全局默认模型（失败时降级），并向模型暴露可调用的工具。
     *
     * <p>toolContext 只传给工具方法（如当前用户 ID），不会发送给模型。</p>
     */
    String chatWithTools(String systemPrompt, String userPrompt,
                         List<ToolCallback> toolCallbacks, Map<String, Object> toolContext);

    /**
     * 多轮对话 + 工具调用。messages 需包含历史消息与本次用户消息（最后一条应为 UserMessage）。
     * modelId 为空时使用全局默认模型；只会选择声明支持工具调用的模型。
     */
    String chatWithTools(Long modelId, String systemPrompt, List<Message> messages,
                         List<ToolCallback> toolCallbacks, Map<String, Object> toolContext);

    /**
     * 多轮对话 + 工具调用 + 流式输出。每收到一个增量 token 回调 onDelta，
     * 返回完整回答文本；候选模型降级规则与非流式一致。
     */
    String streamWithTools(Long modelId, String systemPrompt, List<Message> messages,
                           List<ToolCallback> toolCallbacks, Map<String, Object> toolContext,
                           Consumer<String> onDelta);
}
