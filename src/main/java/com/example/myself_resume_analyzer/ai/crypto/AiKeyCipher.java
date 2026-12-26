package com.example.myself_resume_analyzer.ai.crypto;

import com.example.myself_resume_analyzer.ai.config.AiProperties;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.PostConstruct;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;

import javax.crypto.Cipher;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.SecureRandom;
import java.util.Arrays;
import java.util.Base64;

/**
 * AI Provider API Key 的加解密工具。
 *
 * <p>算法：AES/GCM/NoPadding，12 字节随机 IV，128-bit tag。
 * 密文格式：{@code v1.} + Base64(IV || ciphertext || tag)。</p>
 */
@Slf4j
@Component
public class AiKeyCipher {

    private static final String PREFIX = "v1.";
    private static final int IV_LENGTH = 12;
    private static final int TAG_LENGTH_BIT = 128;
    private static final String DEFAULT_KEY = "dev-only-change-me-ai-key";

    private final SecureRandom secureRandom = new SecureRandom();

    @Resource
    private AiProperties aiProperties;

    private SecretKeySpec keySpec;

    @PostConstruct
    public void init() {
        String rawKey = aiProperties.getEncryptionKey();
        if (rawKey == null || rawKey.isBlank()) {
            throw new IllegalStateException("ai.encryption-key 未配置");
        }
        if (DEFAULT_KEY.equals(rawKey)) {
            log.warn("当前使用默认 AI 加密密钥，生产环境请通过 AI_ENCRYPTION_KEY 注入高熵值");
        }
        try {
            byte[] key = MessageDigest.getInstance("SHA-256")
                    .digest(rawKey.getBytes(StandardCharsets.UTF_8));
            this.keySpec = new SecretKeySpec(key, "AES");
        } catch (Exception e) {
            throw new IllegalStateException("初始化 AI 加密密钥失败", e);
        }
    }

    public String encrypt(String plainText) {
        if (plainText == null) {
            return null;
        }
        try {
            byte[] iv = new byte[IV_LENGTH];
            secureRandom.nextBytes(iv);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.ENCRYPT_MODE, keySpec, new GCMParameterSpec(TAG_LENGTH_BIT, iv));
            byte[] cipherText = cipher.doFinal(plainText.getBytes(StandardCharsets.UTF_8));
            byte[] payload = ByteBuffer.allocate(iv.length + cipherText.length)
                    .put(iv)
                    .put(cipherText)
                    .array();
            return PREFIX + Base64.getEncoder().encodeToString(payload);
        } catch (Exception e) {
            log.error("AI Key 加密失败", e);
            throw new BusinessException(ResultCode.AI_CRYPTO_ERROR.getCode(), "API Key 加密失败");
        }
    }

    public String decrypt(String encryptedText) {
        if (encryptedText == null || encryptedText.isBlank()) {
            return null;
        }
        if (!encryptedText.startsWith(PREFIX)) {
            throw new BusinessException(ResultCode.AI_CRYPTO_ERROR.getCode(), "API Key 密文格式不合法");
        }
        try {
            byte[] payload = Base64.getDecoder().decode(encryptedText.substring(PREFIX.length()));
            if (payload.length <= IV_LENGTH) {
                throw new IllegalArgumentException("密文长度不合法");
            }
            byte[] iv = Arrays.copyOfRange(payload, 0, IV_LENGTH);
            byte[] cipherText = Arrays.copyOfRange(payload, IV_LENGTH, payload.length);
            Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE, keySpec, new GCMParameterSpec(TAG_LENGTH_BIT, iv));
            return new String(cipher.doFinal(cipherText), StandardCharsets.UTF_8);
        } catch (BusinessException e) {
            throw e;
        } catch (Exception e) {
            log.error("AI Key 解密失败，请检查 ai.encryption-key 是否变更");
            throw new BusinessException(ResultCode.AI_CRYPTO_ERROR.getCode(),
                    "API Key 解密失败，请管理员重新配置");
        }
    }

    /**
     * 脱敏展示：保留末 4 位，其余用 **** 代替。
     */
    public String mask(String plainKey) {
        if (plainKey == null || plainKey.isBlank()) {
            return null;
        }
        if (plainKey.length() <= 8) {
            return "****";
        }
        return "****" + plainKey.substring(plainKey.length() - 4);
    }
}
