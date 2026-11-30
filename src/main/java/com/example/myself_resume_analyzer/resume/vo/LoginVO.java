package com.example.myself_resume_analyzer.resume.vo;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;

@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginVO  implements Serializable {
    private String token;
    private String sessionId;
    private Long userId;
    private String username;
    private String role;
    private Integer status;//个人帐号状态：1/0

    // 新设备登录：需要短信验证时使用
    private Boolean needDeviceVerify;
    private String challengeId;
    private String phoneMasked;
    private Integer expireIn;
}
