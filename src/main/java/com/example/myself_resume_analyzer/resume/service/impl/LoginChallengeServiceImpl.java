package com.example.myself_resume_analyzer.resume.service.impl;

import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.ChallengeException;
import com.example.myself_resume_analyzer.common.sms.SmsSender;
import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.dto.LoginChallenge;
import com.example.myself_resume_analyzer.resume.service.LoginChallengeService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.LocalDateTime;
import java.util.HexFormat;
import java.util.UUID;
import java.util.concurrent.TimeUnit;

/**
 * 新设备登录挑战：验证码、尝试次数、重发间隔。
 * 挑战数据只放 Redis，5 分钟有效。
 */
@Service
@Slf4j
public class LoginChallengeServiceImpl implements LoginChallengeService {

    private static final long CHALLENGE_TTL_MINUTES = 5;
    private static final int MAX_ATTEMPTS = 5;
    private static final long RESEND_INTERVAL_SECONDS = 60;
    private static final SecureRandom RANDOM = new SecureRandom();

    @Resource
    private RedisTemplate redisTemplate;

    @Resource
    private SmsSender smsSender;

    @Override
    public String createChallenge(Long userId, String phone, DeviceInfoDTO device, String code) {
        String challengeId = UUID.randomUUID().toString();
        LocalDateTime now = LocalDateTime.now();

        LoginChallenge challenge = LoginChallenge.builder()
                .userId(userId)
                .phone(phone)
                .deviceId(device.getDeviceId())
                .machineHint(device.getMachineHint())
                .deviceName(device.getDeviceName())
                .ip(device.getIp())
                .userAgent(device.getUserAgent())
                .codeHash(sha256(code))
                .attempts(0)
                .lastSentAt(now)
                .expireAt(now.plusMinutes(CHALLENGE_TTL_MINUTES))
                .build();

        redisTemplate.opsForValue().set(
                key(challengeId), challenge, CHALLENGE_TTL_MINUTES, TimeUnit.MINUTES
        );
        smsSender.sendLoginCode(phone, code);
        log.info("创建新设备登录挑战 userId={}, challengeId={}", userId, challengeId);
        return challengeId;
    }

    @Override
    public LoginChallenge verify(String challengeId, String code) {
        if (challengeId == null || challengeId.isBlank()) {
            throw new ChallengeException(ResultCode.CHALLENGE_NOT_EXIST);
        }
        if (code == null || code.isBlank()) {
            throw new ChallengeException(ResultCode.SMS_CODE_ERROR);
        }

        LoginChallenge challenge = get(challengeId);
        if (challenge == null) {
            throw new ChallengeException(ResultCode.CHALLENGE_NOT_EXIST);
        }
        if (challenge.getExpireAt() == null || challenge.getExpireAt().isBefore(LocalDateTime.now())) {
            delete(challengeId);
            throw new ChallengeException(ResultCode.SMS_CODE_EXPIRED);
        }

        int attempts = challenge.getAttempts() == null ? 0 : challenge.getAttempts();
        if (attempts >= MAX_ATTEMPTS) {
            delete(challengeId);
            throw new ChallengeException(ResultCode.SMS_CODE_ERROR);
        }

        if (!sha256(code).equals(challenge.getCodeHash())) {
            challenge.setAttempts(attempts + 1);
            save(challengeId, challenge);
            throw new ChallengeException(ResultCode.SMS_CODE_ERROR);
        }

        delete(challengeId);
        return challenge;
    }

    @Override
    public void resend(String challengeId) {
        if (challengeId == null || challengeId.isBlank()) {
            throw new ChallengeException(ResultCode.CHALLENGE_NOT_EXIST);
        }

        LoginChallenge challenge = get(challengeId);
        if (challenge == null) {
            throw new ChallengeException(ResultCode.CHALLENGE_NOT_EXIST);
        }

        LocalDateTime now = LocalDateTime.now();
        if (challenge.getExpireAt() == null || challenge.getExpireAt().isBefore(now)) {
            delete(challengeId);
            throw new ChallengeException(ResultCode.SMS_CODE_EXPIRED);
        }
        if (challenge.getLastSentAt() != null
                && challenge.getLastSentAt().plusSeconds(RESEND_INTERVAL_SECONDS).isAfter(now)) {
            throw new ChallengeException(ResultCode.SMS_SEND_TOO_FREQUENT);
        }

        String code = generateCode();
        challenge.setCodeHash(sha256(code));
        challenge.setAttempts(0);
        challenge.setLastSentAt(now);
        save(challengeId, challenge);
        smsSender.sendLoginCode(challenge.getPhone(), code);
        log.info("重新发送新设备登录验证码 challengeId={}", challengeId);
    }

    @Override
    public String generateCode() {
        return String.format("%06d", RANDOM.nextInt(1_000_000));
    }

    private LoginChallenge get(String challengeId) {
        return (LoginChallenge) redisTemplate.opsForValue().get(key(challengeId));
    }

    private void save(String challengeId, LoginChallenge challenge) {
        Long ttl = redisTemplate.getExpire(key(challengeId), TimeUnit.SECONDS);
        long seconds = (ttl == null || ttl <= 0)
                ? CHALLENGE_TTL_MINUTES * 60
                : ttl;
        redisTemplate.opsForValue().set(key(challengeId), challenge, seconds, TimeUnit.SECONDS);
    }

    private void delete(String challengeId) {
        redisTemplate.delete(key(challengeId));
    }

    private String key(String challengeId) {
        return "auth:challenge:" + challengeId;
    }

    private String sha256(String input) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] hash = digest.digest(input.getBytes(StandardCharsets.UTF_8));
            return HexFormat.of().formatHex(hash);
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 not available", e);
        }
    }
}
