package com.example.myself_resume_analyzer.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
public class AiProviderUpdateDTO {

    @NotBlank(message = "providerName 不能为空")
    private String providerName;

    @NotBlank(message = "baseUrl 不能为空")
    private String baseUrl;

    /** 为空表示保留原 Key */
    @Schema(accessMode = Schema.AccessMode.WRITE_ONLY)
    private String apiKey;

    private Integer enabled;
    private Integer sort;
    private String remark;
}
