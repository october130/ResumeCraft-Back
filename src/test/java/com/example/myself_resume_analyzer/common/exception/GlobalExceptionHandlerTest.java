package com.example.myself_resume_analyzer.common.exception;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;

class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void genericExceptionDoesNotLeakUpstreamDetails() {
        RuntimeException upstream = new RuntimeException(
                "org.springframework.ai.retry.NonTransientAiException: HTTP 401 - "
                        + "{\"code\":\"InvalidApiKey\",\"message\":\"Invalid API-key\",\"request_id\":\"req-123\"}");

        Result result = handler.handleException(upstream);

        assertEquals(ResultCode.SERVER_ERROR.getCode(), result.getCode());
        assertEquals(ResultCode.SERVER_ERROR.getMessage(), result.getMessage());
        assertFalse(result.getMessage().contains("InvalidApiKey"));
        assertFalse(result.getMessage().contains("request_id"));
        assertFalse(result.getMessage().contains("HTTP 401"));
    }

    @Test
    void wrappedBusinessExceptionKeepsItsCodeAndMessage() {
        RuntimeException wrapped = new RuntimeException(new BusinessException(
                ResultCode.AI_NO_AVAILABLE_MODEL.getCode(), "暂无可用 AI 模型，请联系管理员"));

        Result result = handler.handleException(wrapped);

        assertEquals(ResultCode.AI_NO_AVAILABLE_MODEL.getCode(), result.getCode());
        assertEquals("暂无可用 AI 模型，请联系管理员", result.getMessage());
    }

    @Test
    void businessExceptionHandlerKeepsSafeMessage() {
        BusinessException ex = new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(),
                ResultCode.AI_UPSTREAM_ERROR.getMessage());

        Result result = handler.handleBusinessException(ex);

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), result.getCode());
        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getMessage(), result.getMessage());
    }
}
