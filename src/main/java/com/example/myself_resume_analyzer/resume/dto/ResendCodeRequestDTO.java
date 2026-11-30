package com.example.myself_resume_analyzer.resume.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "重新发送登录验证码参数")
public class ResendCodeRequestDTO {

    @NotBlank(message = "challengeId不能为空")
    @Schema(description = "登录挑战ID")
    private String challengeId;
}
