package com.example.myself_resume_analyzer.ai.vo;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

/**
 * AI 面试助手单轮问答响应。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
@Schema(description = "AI 面试助手响应")
public class AiHelperChatResponse {

    @Schema(description = "助手回答文本")
    private String answer;
}
