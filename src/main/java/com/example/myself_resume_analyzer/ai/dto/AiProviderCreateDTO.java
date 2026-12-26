package com.example.myself_resume_analyzer.ai.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import lombok.Data;

@Data
public class AiProviderCreateDTO {

    @NotBlank(message = "providerCode 不能为空")
    @Pattern(regexp = "^[a-z0-9_-]{2,32}$", message = "providerCode 只能包含小写字母、数字、下划线和短横线，长度 2-32")
    private String providerCode;

    @NotBlank(message = "providerName 不能为空")
    private String providerName;

    @NotBlank(message = "baseUrl 不能为空")
    private String baseUrl;

    @Schema(accessMode = Schema.AccessMode.WRITE_ONLY)
    private String apiKey;

    private Integer enabled = 1;
    private Integer sort = 0;
    private String remark;
}
