package com.example.myself_resume_analyzer.agent.controller;

import com.example.myself_resume_analyzer.agent.dto.AgentChatRequest;
import com.example.myself_resume_analyzer.agent.service.AgentConversationMemory;
import com.example.myself_resume_analyzer.agent.tool.AgentToolGuard;
import com.example.myself_resume_analyzer.agent.tool.LimitedToolCallback;
import com.example.myself_resume_analyzer.agent.tool.ResumeTools;
import com.example.myself_resume_analyzer.agent.vo.AgentChatResponse;
import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.annotation.RateLimit;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.PreDestroy;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 职达智能求职助手入口：多轮会话记忆 + 工具调用 + 知识库检索 + SSE 流式输出。
 */
@RestController
@RequestMapping("/api/agent")
@Slf4j
@Tag(name = "AI 助手接口")
public class AgentController {

    private static final long STREAM_TIMEOUT_MS = 180_000L;

    private static final String SYSTEM_PROMPT = """
            你是「职达」平台的 AI 求职助手，帮助求职者了解和管理自己的简历、评估结果与面试记录。
            你可以调用以下工具（工具内部只会读取或操作当前登录用户自己的数据）：
            - get_my_resume：查看某份简历（默认最近一份）的正文、解析状态和目标岗位 JD
            - list_my_resumes：列出当前用户最近的简历及最新评分
            - get_my_resume_evaluation：查看简历最新评估的总分、各维度分数、优点和改进建议
            - list_my_interviews：列出当前用户最近的面试记录
            - get_interview_detail：查看某场面试的逐题详情、得分、反馈和总体评价
            - search_career_knowledge：检索岗位 JD 与面试题库知识库
            - reanalyze_my_resume：重新解析并评估一份解析失败的简历（写操作，会修改数据）
            规则：
            1. 涉及用户简历、评估或面试数据时必须先调用工具获取真实数据，不要编造；用户未指定简历时默认使用最近一份。
            2. 通用求职知识、岗位要求、面试题可以调用 search_career_knowledge；检索失败时如实说明，不要编造资料。
            3. 如果工具返回没有简历、尚未解析、解析失败、还没有评估结果等状态，如实告知用户，不要猜测内容。
            4. 只能访问当前用户自己的数据；工具返回不存在或无权访问时如实说明。
            5. 不要在一次回答中重复调用同一个工具获取相同数据；工具调用次数有限，拿到足够信息后直接回答。
            6. 结合上下文理解用户的追问，指代（如“它”“第二份”）不能确定时先调用工具确认。
            7. reanalyze_my_resume 会触发真实写操作：只有当用户在消息中明确要求重新分析某份简历时才可调用；用户未明确要求时先询问确认，得到同意后再调用。
            8. 用简体中文回答，语气专业、简洁、直接，先给结论再给建议。
            """;

    @Resource
    private AiChatService aiChatService;

    @Resource
    private ResumeTools resumeTools;

    @Resource
    private AgentConversationMemory conversationMemory;

    @Resource
    private AgentToolGuard toolGuard;

    @Value("${agent.chat.max-tool-calls:6}")
    private int maxToolCalls;

    private final ExecutorService streamExecutor = Executors.newVirtualThreadPerTaskExecutor();

    @PostMapping("/chat")
    @Operation(summary = "简历助手对话（支持多轮会话与工具调用）")
    @RateLimit(key = "agent:chat", limit = 20, time = 60)
    public Result<AgentChatResponse> chat(@Valid @RequestBody AgentChatRequest request,
                                          HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        if (userId == null) {
            return Result.error(ResultCode.UNAUTHORIZED);
        }
        String conversationId = conversationMemory.normalizeConversationId(request.getConversationId());
        log.info("用户 {} 请求简历助手, conversationId={}, modelId={}, 消息长度={}",
                userId, conversationId, request.getModelId(), request.getMessage().length());

        String generation = conversationMemory.generation(userId, conversationId);
        List<Message> messages = new ArrayList<>(conversationMemory.load(userId, conversationId));
        messages.add(new UserMessage(request.getMessage()));

        String answer = aiChatService.chatWithTools(
                request.getModelId(),
                SYSTEM_PROMPT,
                messages,
                buildToolCallbacks(true),
                buildToolContext(userId, conversationId));

        conversationMemory.appendTurn(userId, conversationId, generation, request.getMessage(), answer);
        return Result.success(AgentChatResponse.builder()
                .conversationId(conversationId)
                .answer(answer)
                .build());
    }

    @PostMapping(value = "/chat/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    @Operation(summary = "简历助手流式对话（SSE，支持多轮会话与工具调用）")
    @RateLimit(key = "agent:chat:stream", limit = 20, time = 60)
    public SseEmitter chatStream(@Valid @RequestBody AgentChatRequest request,
                                 HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        if (userId == null) {
            throw new BusinessException(ResultCode.UNAUTHORIZED.getCode(), "未登录或登录已过期");
        }
        String conversationId = conversationMemory.normalizeConversationId(request.getConversationId());
        log.info("用户 {} 请求简历助手(流式), conversationId={}, modelId={}, 消息长度={}",
                userId, conversationId, request.getModelId(), request.getMessage().length());

        SseEmitter emitter = new SseEmitter(STREAM_TIMEOUT_MS);
        streamExecutor.execute(() -> {
            try {
                String generation = conversationMemory.generation(userId, conversationId);
                List<Message> messages = new ArrayList<>(conversationMemory.load(userId, conversationId));
                messages.add(new UserMessage(request.getMessage()));

                String answer = aiChatService.streamWithTools(
                        request.getModelId(),
                        SYSTEM_PROMPT,
                        messages,
                        buildToolCallbacks(true),
                        buildToolContext(userId, conversationId),
                        delta -> sendEvent(emitter, "delta", Map.of("content", delta)));

                conversationMemory.appendTurn(userId, conversationId, generation, request.getMessage(), answer);
                Map<String, Object> done = new LinkedHashMap<>();
                done.put("conversationId", conversationId);
                done.put("answer", answer);
                sendEvent(emitter, "done", done);
                emitter.complete();
            } catch (BusinessException e) {
                sendEvent(emitter, "error", Map.of("message",
                        e.getMessage() == null ? "AI 服务暂时不可用，请稍后重试" : e.getMessage()));
                emitter.complete();
            } catch (Exception e) {
                log.warn("Agent 流式对话失败, userId={}, conversationId={}", userId, conversationId, e);
                sendEvent(emitter, "error", Map.of("message", "AI 服务暂时不可用，请稍后重试"));
                emitter.complete();
            }
        });
        return emitter;
    }

    @DeleteMapping("/chat/{conversationId}")
    @Operation(summary = "清空助手会话记忆")
    @RateLimit(key = "agent:chat:clear", limit = 20, time = 60)
    public Result<String> clearConversation(@PathVariable String conversationId,
                                            HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        if (userId == null) {
            return Result.error(ResultCode.UNAUTHORIZED);
        }
        String normalized = conversationMemory.normalizeConversationId(conversationId);
        conversationMemory.clear(userId, normalized);
        return Result.success("会话记忆已清空");
    }

    private List<ToolCallback> buildToolCallbacks(boolean strict) {
        List<ToolCallback> raw = Arrays.asList(ToolCallbacks.from(resumeTools));
        return LimitedToolCallback.wrap(raw, maxToolCalls, toolGuard, strict);
    }

    private Map<String, Object> buildToolContext(Long userId, String conversationId) {
        Map<String, Object> context = new LinkedHashMap<>();
        context.put(ResumeTools.USER_ID_KEY, userId);
        context.put(LimitedToolCallback.CONVERSATION_ID_KEY, conversationId);
        return context;
    }

    private void sendEvent(SseEmitter emitter, String eventName, Object data) {
        try {
            emitter.send(SseEmitter.event().name(eventName).data(data, MediaType.APPLICATION_JSON));
        } catch (Exception e) {
            log.debug("SSE 事件发送失败（客户端可能已断开）, event={}, reason={}", eventName, e.getMessage());
        }
    }

    @PreDestroy
    public void shutdownStreamExecutor() {
        streamExecutor.shutdownNow();
    }
}
