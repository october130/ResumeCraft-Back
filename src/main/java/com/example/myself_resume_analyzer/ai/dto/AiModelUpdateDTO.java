package com.example.myself_resume_analyzer.ai.dto;

import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

import java.math.BigDecimal;

@Data
public class AiModelUpdateDTO {

    @NotBlank(message = "modelName 不能为空")
    private String modelName;

    private String displayName;

    @DecimalMin(value = "0.00", message = "temperature 不能小于 0")
    @DecimalMax(value = "2.00", message = "temperature 不能大于 2")
    private BigDecimal temperature;

    @Min(value = 1, message = "maxTokens 不能小于 1")
    @Max(value = 32768, message = "maxTokens 不能大于 32768")
    private Integer maxTokens;

    @DecimalMin(value = "0.00", message = "topP 不能小于 0")
    @DecimalMax(value = "1.00", message = "topP 不能大于 1")
    private BigDecimal topP;

    private Integer supportsStream;
    private Integer supportsTool;
    private Integer supportsVision;
    private Integer enabled;
    private Integer sort;
    private String remark;
}
