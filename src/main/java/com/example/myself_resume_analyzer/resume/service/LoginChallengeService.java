package com.example.myself_resume_analyzer.resume.service;

import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.dto.LoginChallenge;

public interface LoginChallengeService {

    /**
     * 创建新设备登录挑战并发送验证码。
     *
     * @return challengeId
     */
    String createChallenge(Long userId, String phone, DeviceInfoDTO device, String code);

    /**
     * 校验验证码，成功返回挑战信息，失败抛 ChallengeException。
     */
    LoginChallenge verify(String challengeId, String code);

    /**
     * 重新发送验证码，60 秒内不允许重复发送。
     */
    void resend(String challengeId);

    /**
     * 生成 6 位数字验证码。
     */
    String generateCode();
}
