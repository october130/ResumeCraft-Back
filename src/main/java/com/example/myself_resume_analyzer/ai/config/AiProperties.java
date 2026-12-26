package com.example.myself_resume_analyzer.ai.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 多模型 Provider 配置。
 */
@Data
@Component
@ConfigurationProperties(prefix = "ai")
public class AiProperties {

    /** API Key 加密主密钥，经 SHA-256 派生 AES-256 密钥 */
    private String encryptionKey = "dev-only-change-me-ai-key";

    private Chat chat = new Chat();

    @Data
    public static class Chat {
        private int connectTimeoutMs = 5000;
        private int readTimeoutMs = 60000;
        /** 最多降级到几个不同 Provider 的模型 */
        private int fallbackMax = 1;
    }
}
