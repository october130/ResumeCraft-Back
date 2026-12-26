package com.example.myself_resume_analyzer.ai.vo;

import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
public class AiModelVO {

    private Long id;
    private Long providerId;
    private String providerName;
    private String modelName;
    private String displayName;
    private BigDecimal temperature;
    private Integer maxTokens;
    private BigDecimal topP;
    private Integer supportsStream;
    private Integer supportsTool;
    private Integer supportsVision;
    private Integer enabled;
    private Integer isDefault;
    private Integer sort;
    private String remark;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
