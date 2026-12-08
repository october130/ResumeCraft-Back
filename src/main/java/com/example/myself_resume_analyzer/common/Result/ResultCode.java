package com.example.myself_resume_analyzer.common.Result;

import lombok.Getter;

@Getter
public enum ResultCode {

    SUCCESS(200, "成功"),
    PARAM_ERROR(400, "参数错误"),
    UNAUTHORIZED(401, "未登录或token已过期"),
    FORBIDDEN(403, "无权限"),
    NOT_FOUND(404, "资源不存在"),
    PHONE_EXIST(405, "手机号已存在"),
    PASSWORD_ERROR(406, "手机号或者密码错误"),
    USER_NOT_EXIST(407, "用户不存在"),
    RANDOM_NOT_EXIST(408, "手机验证码输入错误"),
    ACCOUNT_BANNED(409, "账号已被禁用"),
    SMS_CODE_ERROR(410, "短信验证码错误"),
    SMS_CODE_EXPIRED(411, "短信验证码已过期"),
    SMS_SEND_TOO_FREQUENT(412, "验证码发送过于频繁"),
    CHALLENGE_NOT_EXIST(413, "验证会话不存在，请重新登录"),
    LOGIN_TOO_FREQUENT(429, "登录尝试过于频繁，请稍后再试"),

    AI_PROVIDER_NOT_FOUND(430, "AI Provider 不存在"),
    AI_MODEL_NOT_FOUND(431, "AI 模型不存在"),
    AI_PROVIDER_DISABLED(432, "AI Provider 已禁用"),
    AI_MODEL_DISABLED(433, "AI 模型已禁用"),
    AI_NO_AVAILABLE_MODEL(434, "暂无可用 AI 模型，请联系管理员"),
    AI_CONNECTIVITY_FAILED(435, "AI 连通性测试失败"),
    AI_CONFIG_INVALID(436, "AI 配置不合法"),
    AI_CRYPTO_ERROR(437, "AI 密钥解密失败"),
    AI_UPSTREAM_ERROR(438, "AI 服务暂时不可用，请稍后重试"),
    AI_KEY_MISSING(439, "API Key 未配置"),

    SERVER_ERROR(500, "服务器内部错误");




    private final int code;
    private final String message;

    ResultCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
