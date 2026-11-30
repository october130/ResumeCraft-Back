package com.example.myself_resume_analyzer.resume.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;
import lombok.Data;

@Data
@Schema(description = "新设备短信验证登录参数")
public class VerifyDeviceRequestDTO {

    @NotBlank(message = "challengeId不能为空")
    @Schema(description = "登录挑战ID")
    private String challengeId;

    @NotBlank(message = "验证码不能为空")
    @Schema(description = "6位短信验证码")
    private String smsCode;
}
