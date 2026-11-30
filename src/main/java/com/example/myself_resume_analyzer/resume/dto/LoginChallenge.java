package com.example.myself_resume_analyzer.resume.dto;

import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.io.Serializable;
import java.time.LocalDateTime;

/**
 * 新设备登录挑战，存 Redis，不落库。
 */
@Data
@Builder
@NoArgsConstructor
@AllArgsConstructor
public class LoginChallenge implements Serializable {

    private static final long serialVersionUID = 1L;

    private Long userId;
    private String phone;
    private String deviceId;
    private String machineHint;
    private String deviceName;
    private String ip;
    private String userAgent;
    private String codeHash;
    private Integer attempts;
    private LocalDateTime lastSentAt;
    private LocalDateTime expireAt;
}
