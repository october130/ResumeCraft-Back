package com.example.myself_resume_analyzer.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 短信发送限流。
 * 默认：同一手机号 + IP，60 秒内最多 20 次。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface SmsSendRateLimit {

    int limit() default 20;

    int windowSeconds() default 60;
}
