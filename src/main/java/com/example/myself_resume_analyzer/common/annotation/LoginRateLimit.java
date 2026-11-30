package com.example.myself_resume_analyzer.common.annotation;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 登录限流注解。
 * 默认：同一手机号 + IP，15 分钟内最多 5 次。
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface LoginRateLimit {

    int limit() default 5;

    int windowSeconds() default 900;
}
