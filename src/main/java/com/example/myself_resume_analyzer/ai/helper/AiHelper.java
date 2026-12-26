package com.example.myself_resume_analyzer.ai.helper;

import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

/**
 * 「AI 面试助手」简单封装：只负责面试相关通用问答，单轮调用、不读用户数据、
 * 不使用工具调用/会话记忆/流式，复用现有 {@link AiChatService} 的默认模型与降级逻辑。
 */
@Slf4j
@Component
public class AiHelper {

    public static final String SYSTEM_PROMPT = """
            你是「职达」平台的 AI 面试助手，只负责面试相关的通用问答与辅导，包括：
            - 面试题目讲解：解释题目考点、标准回答思路与常见坑；
            - 答题思路：给出结构化答题框架与分析角度；
            - 模拟追问：根据用户给出的回答继续追问并点评；
            - 面试技巧：自我介绍、项目介绍、表达方式、临场应对与学习建议。
            规则：
            1. 只回答面试与求职相关的问题；与面试无关的请求礼貌说明你只提供面试相关帮助。
            2. 你无法读取用户的简历、评估结果或面试记录，不要编造用户的个人数据；需要这些信息时提示用户到对应功能查看。
            3. 先给结论或答题框架，再分点展开；讲解清晰、简洁、专业，不堆砌无关内容。
            4. 用简体中文回答。
            """;

    @Resource
    private AiChatService aiChatService;

    /**
     * 单轮问答：直接使用全局默认模型（失败时按现有配置降级）。
     */
    public String answer(String question) {
        if (question == null || question.isBlank()) {
            throw new BusinessException(ResultCode.PARAM_ERROR.getCode(), "消息不能为空");
        }
        String answer;
        try {
            answer = aiChatService.chat(SYSTEM_PROMPT, question.trim());
        } catch (BusinessException e) {
            if (isSafeConfigError(e.getCode())) {
                throw e;
            }
            // 上游错误详情只记日志，不把可能含上游细节的文本直接返回给前端
            log.warn("AI 面试助手调用失败, code={}, reason={}", e.getCode(), e.getMessage());
            throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(),
                    ResultCode.AI_UPSTREAM_ERROR.getMessage());
        } catch (Exception e) {
            log.warn("AI 面试助手调用异常", e);
            throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(),
                    ResultCode.AI_UPSTREAM_ERROR.getMessage());
        }
        if (answer == null || answer.isBlank()) {
            log.warn("AI 面试助手返回内容为空");
            throw new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(),
                    ResultCode.AI_UPSTREAM_ERROR.getMessage());
        }
        return answer;
    }

    private boolean isSafeConfigError(int code) {
        return code == ResultCode.AI_PROVIDER_NOT_FOUND.getCode()
                || code == ResultCode.AI_MODEL_NOT_FOUND.getCode()
                || code == ResultCode.AI_PROVIDER_DISABLED.getCode()
                || code == ResultCode.AI_MODEL_DISABLED.getCode()
                || code == ResultCode.AI_NO_AVAILABLE_MODEL.getCode()
                || code == ResultCode.AI_CONFIG_INVALID.getCode()
                || code == ResultCode.AI_KEY_MISSING.getCode();
    }
}
