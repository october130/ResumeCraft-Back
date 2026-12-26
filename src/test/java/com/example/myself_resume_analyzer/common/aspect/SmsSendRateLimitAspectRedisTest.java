package com.example.myself_resume_analyzer.common.aspect;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.annotation.SmsSendRateLimit;
import org.aspectj.lang.ProceedingJoinPoint;
import com.example.myself_resume_analyzer.support.IsolatedRedisTest;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.reflect.Method;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "zhida.integration", matches = "true")
class SmsSendRateLimitAspectRedisTest extends IsolatedRedisTest {

    private SmsSendRateLimitAspect aspect;
    private SmsSendRateLimit annotation;

    @BeforeEach
    void setUp() throws Exception {
        aspect = new SmsSendRateLimitAspect();
        ReflectionTestUtils.setField(aspect, "stringRedisTemplate", template);
        Method method = AnnotatedTarget.class.getMethod("dummy", String.class);
        annotation = method.getAnnotation(SmsSendRateLimit.class);
    }

    @Test
    void windowCountSetsTtlAndRejectsBeyondLimit() throws Throwable {
        String phone = "13800000001";
        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{phone});
        when(pjp.proceed()).thenReturn(Result.success("ok"));

        Object first = aspect.around(pjp, annotation);
        Object second = aspect.around(pjp, annotation);
        Object third = aspect.around(pjp, annotation);

        assertEquals(ResultCode.SUCCESS.getCode(), ((Result) first).getCode());
        assertEquals(ResultCode.SUCCESS.getCode(), ((Result) second).getCode());
        assertEquals(ResultCode.SMS_SEND_TOO_FREQUENT.getCode(), ((Result) third).getCode());
        String key = "rate:sms:send:" + phone + ":unknown";
        assertEquals("3", template.opsForValue().get(key));
        Long ttl = template.getExpire(key, TimeUnit.SECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 60, "ttl must be set, was " + ttl);
    }

    @Test
    void existingCounterWithoutTtlGetsTtlRepaired() throws Throwable {
        String phone = "13800000002";
        String key = "rate:sms:send:" + phone + ":unknown";
        template.opsForValue().set(key, "5");
        assertEquals(-1L, template.getExpire(key, TimeUnit.SECONDS));

        ProceedingJoinPoint pjp = mock(ProceedingJoinPoint.class);
        when(pjp.getArgs()).thenReturn(new Object[]{phone});
        when(pjp.proceed()).thenReturn(Result.success("ok"));

        Object result = aspect.around(pjp, annotation);

        assertEquals(ResultCode.SMS_SEND_TOO_FREQUENT.getCode(), ((Result) result).getCode());
        Long ttl = template.getExpire(key, TimeUnit.SECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 60, "original key without TTL should be repaired, ttl=" + ttl);
    }

    public static class AnnotatedTarget {
        @SmsSendRateLimit(limit = 2, windowSeconds = 60)
        public void dummy(String phone) {
        }
    }
}
