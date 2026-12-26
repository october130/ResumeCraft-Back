package com.example.myself_resume_analyzer.agent.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import lombok.Data;

@Data
public class AgentChatRequest {

    @NotBlank(message = "消息不能为空")
    @Size(max = 2000, message = "单条消息不能超过 2000 字")
    private String message;

    /**
     * 多轮会话 ID，首次对话不传，由后端生成并在响应中返回。
     */
    @Size(max = 64, message = "会话 ID 不能超过 64 个字符")
    private String conversationId;

    /**
     * 可选：指定模型 ID，不传使用全局默认模型。
     */
    private Long modelId;
}
