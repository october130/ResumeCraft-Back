package com.example.myself_resume_analyzer.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;

import java.math.BigDecimal;
import java.time.LocalDateTime;

@Data
@TableName("ai_model")
public class AiModel {

    @TableId(type = IdType.AUTO)
    private Long id;

    private Long providerId;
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
