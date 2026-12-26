package com.example.myself_resume_analyzer.ai.config;

import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.http.HttpMethod;
import org.springframework.http.client.ClientHttpResponse;
import org.springframework.util.StreamUtils;
import org.springframework.web.client.ResponseErrorHandler;

import java.io.IOException;
import java.net.URI;
import java.nio.charset.StandardCharsets;

/**
 * 把上游 HTTP 状态码映射为 Spring AI 的异常类型：
 * 408/429/5xx 可重试、可降级；其余 4xx 不可重试。
 * 错误信息会做脱敏和截断，避免把 Key 写入日志。
 */
public class AiHttpErrorHandler implements ResponseErrorHandler {

    @Override
    public boolean hasError(ClientHttpResponse response) throws IOException {
        return response.getStatusCode().isError();
    }

    @Override
    public void handleError(URI url, HttpMethod method, ClientHttpResponse response) throws IOException {
        int code = response.getStatusCode().value();
        String body = StreamUtils.copyToString(response.getBody(), StandardCharsets.UTF_8);
        String message = code + " - " + sanitize(body);
        if (code == 408 || code == 429 || code >= 500) {
            throw new TransientAiException(message);
        }
        throw new NonTransientAiException(message);
    }

    private String sanitize(String body) {
        if (body == null || body.isBlank()) {
            return "empty body";
        }
        String cleaned = body
                .replaceAll("(?i)bearer\\s+[A-Za-z0-9._\\-]+", "Bearer ****")
                .replaceAll("sk-[A-Za-z0-9._\\-]+", "sk-****");
        return cleaned.length() <= 300 ? cleaned : cleaned.substring(0, 300) + "...";
    }
}
