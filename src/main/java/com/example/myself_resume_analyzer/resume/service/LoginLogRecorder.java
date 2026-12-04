package com.example.myself_resume_analyzer.resume.service;

import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.entity.LoginLog;
import com.example.myself_resume_analyzer.resume.mapper.LoginLogMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;

/**
 * 登录审计记录。
 * 写入失败只记 warn，不影响登录主流程。
 */
@Component
@Slf4j
public class LoginLogRecorder {

    public static final String USER_NOT_EXIST = "用户不存在";
    public static final String ACCOUNT_DISABLED = "账号已禁用";
    public static final String PASSWORD_ERROR = "密码错误";
    public static final String SMS_CODE_INVALID = "短信验证码错误";
    public static final String SMS_CODE_EXPIRED = "短信验证码已过期";
    public static final String CHALLENGE_NOT_EXIST = "验证会话不存在";

    private static final int RISK_NORMAL = 0;
    private static final int RISK_SUSPICIOUS = 1;

    @Resource
    private LoginLogMapper loginLogMapper;

    public void recordSuccess(Long userId, String phone, DeviceInfoDTO device) {
        record(userId, phone, device, true, null, RISK_NORMAL);
    }

    public void recordFailure(Long userId, String phone, DeviceInfoDTO device, String failReason) {
        record(userId, phone, device, false, failReason, RISK_SUSPICIOUS);
    }

    private void record(Long userId, String phone, DeviceInfoDTO device, boolean success,
                        String failReason, int riskLevel) {
        try {
            LoginLog entry = new LoginLog()
                    .setUserId(userId)
                    .setPhone(truncate(phone, 20))
                    .setDeviceId(truncate(device == null ? null : device.getDeviceId(), 64))
                    .setMachineHint(truncate(device == null ? null : device.getMachineHint(), 64))
                    .setIp(truncate(device == null ? null : device.getIp(), 64))
                    .setUserAgent(truncate(device == null ? null : device.getUserAgent(), 512))
                    .setResult(success ? 1 : 0)
                    .setFailReason(truncate(failReason, 128))
                    .setRiskLevel(riskLevel)
                    .setLoginTime(LocalDateTime.now());
            loginLogMapper.insert(entry);
        } catch (Exception e) {
            log.warn("登录日志写入失败 userId={}, phone={}, success={}", userId, phone, success, e);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
