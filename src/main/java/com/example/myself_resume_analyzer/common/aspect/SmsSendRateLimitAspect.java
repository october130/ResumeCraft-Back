package com.example.myself_resume_analyzer.common.aspect;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.annotation.SmsSendRateLimit;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestAttributes;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.util.List;
import org.springframework.data.redis.core.script.DefaultRedisScript;

/**
 * 短信发送限流：同一手机号 + IP，在时间窗口内最多发送 limit 次。
 * 与登录限流不同，发送成功也不清零，由窗口自然过期。
 */
@Aspect
@Component
@Slf4j
public class SmsSendRateLimitAspect {

    private static final DefaultRedisScript<Long> COUNT = new DefaultRedisScript<>(
            "local n = redis.call('INCR', KEYS[1]); "
                    + "if redis.call('TTL', KEYS[1]) < 0 then redis.call('EXPIRE', KEYS[1], ARGV[1]) end; return n",
            Long.class);

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Around("@annotation(smsSendRateLimit)")
    public Object around(ProceedingJoinPoint pjp, SmsSendRateLimit smsSendRateLimit) throws Throwable {
        String phone = resolvePhone(pjp);
        String ip = currentIp();
        String key = "rate:sms:send:" + phone + ":" + ip;

        Long count = stringRedisTemplate.execute(COUNT, List.of(key), String.valueOf(smsSendRateLimit.windowSeconds()));
        if (count == null || count > smsSendRateLimit.limit()) {
            log.warn("短信发送限流触发 phone={}, ip={}, count={}", phone, ip, count);
            return Result.error(ResultCode.SMS_SEND_TOO_FREQUENT);
        }

        return pjp.proceed();
    }

    private String resolvePhone(ProceedingJoinPoint pjp) {
        for (Object arg : pjp.getArgs()) {
            if (arg instanceof String value && !value.isBlank()) {
                return value;
            }
        }
        return "unknown";
    }

    private String currentIp() {
        RequestAttributes attributes = RequestContextHolder.getRequestAttributes();
        if (attributes instanceof ServletRequestAttributes servletRequestAttributes) {
            HttpServletRequest request = servletRequestAttributes.getRequest();
            String ip = request.getHeader("X-Forwarded-For");
            if (ip != null && !ip.isBlank()) {
                return ip.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return "unknown";
    }
}
