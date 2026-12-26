package com.example.myself_resume_analyzer.ai.controller;

import com.example.myself_resume_analyzer.ai.dto.AiHelperChatRequest;
import com.example.myself_resume_analyzer.ai.helper.AiHelper;
import com.example.myself_resume_analyzer.ai.vo.AiHelperChatResponse;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.annotation.RateLimit;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import lombok.extern.slf4j.Slf4j;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 「AI 面试助手」接口：单轮问答，需登录（由 AuthInterceptor 校验 token）。
 */
@RestController
@RequestMapping("/api/ai-helper")
@Slf4j
@Tag(name = "AI 面试助手接口")
public class AiHelperController {

    @Resource
    private AiHelper aiHelper;

    @PostMapping("/chat")
    @Operation(summary = "AI 面试助手单轮问答")
    @RateLimit(key = "aiHelper:chat", limit = 20, time = 60)
    public Result<AiHelperChatResponse> chat(@Valid @RequestBody AiHelperChatRequest request,
                                             HttpServletRequest httpRequest) {
        Long userId = (Long) httpRequest.getAttribute("userId");
        if (userId == null) {
            return Result.error(ResultCode.UNAUTHORIZED);
        }
        log.info("用户 {} 请求 AI 面试助手, 消息长度={}", userId, request.getMessage().length());
        String answer = aiHelper.answer(request.getMessage());
        return Result.success(AiHelperChatResponse.builder().answer(answer).build());
    }
}
