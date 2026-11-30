package com.example.myself_resume_analyzer.common.sms;

/**
 * 短信发送抽象。
 * 开发环境用 LogSmsSender，生产环境替换为阿里云短信实现。
 */
public interface SmsSender {

    void sendLoginCode(String phone, String code);
}
