package com.example.myself_resume_analyzer.ai.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiConnectionTestVO {

    private Boolean success;
    private Long latencyMs;
    private Long providerId;
    private String modelName;
    private String message;
    private LocalDateTime testedAt;
}
