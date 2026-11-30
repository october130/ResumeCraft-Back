package com.example.myself_resume_analyzer.common.sms;

import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * 开发环境短信实现：只打日志，不真正发送。
 * 测试时从后端控制台拿验证码。
 */
@Service
@Slf4j
public class LogSmsSender implements SmsSender {

    @Override
    public void sendLoginCode(String phone, String code) {
        log.info("【开发环境】登录验证码 phone={}, code={}", phone, code);
    }
}
