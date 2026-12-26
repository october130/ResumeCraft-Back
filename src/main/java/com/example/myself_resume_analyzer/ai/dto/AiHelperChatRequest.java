package com.example.myself_resume_analyzer.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

/**
 * AI 面试助手单轮问答请求。
 */
@Data
@Schema(description = "AI 面试助手请求")
public class AiHelperChatRequest {

    @NotBlank(message = "消息不能为空")
    @Size(max = 2000, message = "单条消息不能超过 2000 字")
    @Schema(description = "用户问题（面试相关问答）", example = "HashMap 的底层原理怎么讲比较清晰？")
    private String message;
}
