package com.example.myself_resume_analyzer.common.aspect;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.annotation.LoginRateLimit;
import com.example.myself_resume_analyzer.resume.dto.LoginRequestDTO;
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

import java.util.concurrent.TimeUnit;

@Aspect
@Component
@Slf4j
public class LoginRateLimitAspect {

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Around("@annotation(loginRateLimit)")
    public Object around(ProceedingJoinPoint pjp, LoginRateLimit loginRateLimit) throws Throwable {
        LoginRequestDTO loginRequest = null;
        for (Object arg : pjp.getArgs()) {
            if (arg instanceof LoginRequestDTO dto) {
                loginRequest = dto;
                break;
            }
        }

        String phone = (loginRequest == null || loginRequest.getPhone() == null)
                ? "unknown" : loginRequest.getPhone();
        String ip = currentIp();
        String key = "rate:login:" + phone + ":" + ip;

        Long count = stringRedisTemplate.opsForValue().increment(key);
        if (count != null && count == 1L) {
            stringRedisTemplate.expire(key, loginRateLimit.windowSeconds(), TimeUnit.SECONDS);
        }
        if (count != null && count > loginRateLimit.limit()) {
            log.warn("登录限流触发 phone={}, ip={}, count={}", phone, ip, count);
            return Result.error(ResultCode.LOGIN_TOO_FREQUENT);
        }

        Object result = pjp.proceed();

        // 登录成功（包括新设备待验证）后清零，避免正常用户被自己误伤
        if (result instanceof Result<?> r && r.getCode() == 200) {
            stringRedisTemplate.delete(key);
        }
        return result;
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
