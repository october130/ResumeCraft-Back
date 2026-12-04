package com.example.myself_resume_analyzer.resume.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.ChallengeException;
import com.example.myself_resume_analyzer.common.utils.JwTUtils;
import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.dto.LoginChallenge;
import com.example.myself_resume_analyzer.resume.dto.LoginRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.RegisterRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.VerifyDeviceRequestDTO;
import com.example.myself_resume_analyzer.resume.entity.User;
import com.example.myself_resume_analyzer.resume.entity.UserSession;
import com.example.myself_resume_analyzer.resume.mapper.UserMapper;
import com.example.myself_resume_analyzer.resume.mapper.UserSessionMapper;
import com.example.myself_resume_analyzer.resume.service.LoginChallengeService;
import com.example.myself_resume_analyzer.resume.service.LoginLogRecorder;
import com.example.myself_resume_analyzer.resume.service.UserService;
import com.example.myself_resume_analyzer.resume.vo.LoginVO;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

@Service
@Slf4j
public class UserServiceImpl implements UserService {

    @Resource
    private UserMapper userMapper;
    @Resource
    private RedisTemplate redisTemplate;
    @Resource
    private JwTUtils jwTUtils;
    @Resource
    private UserSessionMapper userSessionMapper;
    @Resource
    private LoginChallengeService loginChallengeService;
    @Resource
    private LoginLogRecorder loginLogRecorder;

    BCryptPasswordEncoder encoder = new BCryptPasswordEncoder();

    @Override
    public Result<LoginVO> register(RegisterRequestDTO registerRequest) {
        if (registerRequest == null) {
            return Result.error(ResultCode.PARAM_ERROR);
        }
        QueryWrapper<User> query = new QueryWrapper<>();
        query.eq("phone", registerRequest.getPhone());
        User user = userMapper.selectOne(query);
        if (user != null) {
            return Result.error(ResultCode.PHONE_EXIST);
        }
        String code = (String) redisTemplate.opsForValue().get("sms:code:" + registerRequest.getPhone());
        log.info("注册验证码：phone={}, code={}", registerRequest.getPhone(), code);
        if (code == null || !code.equals(registerRequest.getCode())) {
            return Result.error(ResultCode.RANDOM_NOT_EXIST);
        }
        String password = encoder.encode(registerRequest.getPassword());
        user = new User();
        user.setUsername(registerRequest.getUsername());
        user.setPassword(password);
        user.setPhone(registerRequest.getPhone());
        user.setEmail(registerRequest.getEmail());
        user.setRole("USER");
        user.setStatus(1);
        userMapper.insert(user);
        log.info("用户注册成功");
        return Result.success(LoginVO.builder()
                .userId(user.getId())
                .username(user.getUsername())
                .role(user.getRole())
                .status(user.getStatus())
                .build());
    }
    @Override
    @Transactional
    public Result<LoginVO> login(LoginRequestDTO loginRequest, DeviceInfoDTO deviceInfo) {
        if (deviceInfo == null) {
            deviceInfo = new DeviceInfoDTO();
        }

        QueryWrapper<User> query = new QueryWrapper<>();
        query.eq("phone", loginRequest.getPhone());
        User user = userMapper.selectOne(query);
        if (user == null) {
            loginLogRecorder.recordFailure(null, loginRequest.getPhone(), deviceInfo,
                    LoginLogRecorder.USER_NOT_EXIST);
            return Result.error(ResultCode.USER_NOT_EXIST);
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            loginLogRecorder.recordFailure(user.getId(), user.getPhone(), deviceInfo,
                    LoginLogRecorder.ACCOUNT_DISABLED);
            return Result.error(ResultCode.ACCOUNT_BANNED);
        }

        String rawPassword = loginRequest.getPassword();
        String storedPassword = user.getPassword();
        boolean matches;

        if (storedPassword != null && storedPassword.startsWith("$2")) {
            // 已加密：走 BCrypt
            matches = encoder.matches(rawPassword, storedPassword);
        } else {
            // 旧数据：先按明文比对，成功后升级为 BCrypt
            matches = rawPassword.equals(storedPassword);
            if (matches) {
                user.setPassword(encoder.encode(rawPassword));
                userMapper.updateById(user);
                log.info("用户 {} 的密码已升级为 BCrypt", user.getId());
            }
        }

        if (!matches) {
            loginLogRecorder.recordFailure(user.getId(), user.getPhone(), deviceInfo,
                    LoginLogRecorder.PASSWORD_ERROR);
            return Result.error(ResultCode.PASSWORD_ERROR);
        }

        String machineHint = deviceInfo.getMachineHint() == null ? "" : deviceInfo.getMachineHint();
        List<UserSession> activeSessions = findActiveSessions(user.getId());
        boolean sameMachine = activeSessions.stream()
                .anyMatch(session -> !machineHint.isBlank()
                        && machineHint.equals(session.getMachineHint()));

        // 已有活跃会话，且不是同一台机器：不踢旧会话，先发短信
        if (!activeSessions.isEmpty() && !sameMachine) {
            String code = loginChallengeService.generateCode();
            String challengeId = loginChallengeService.createChallenge(
                    user.getId(), user.getPhone(), deviceInfo, code
            );
            return Result.success(LoginVO.builder()
                    .needDeviceVerify(true)
                    .challengeId(challengeId)
                    .phoneMasked(maskPhone(user.getPhone()))
                    .expireIn(300)
                    .build());
        }

        String revokeReason = sameMachine ? "same_device_relogin" : "new_device_login";
        return createSessionAndToken(user, deviceInfo, revokeReason);
    }

    @Override
    @Transactional
    public Result<LoginVO> verifyDeviceLogin(VerifyDeviceRequestDTO request) {
        LoginChallenge challenge;
        try {
            challenge = loginChallengeService.verify(request.getChallengeId(), request.getSmsCode());
        } catch (ChallengeException e) {
            loginLogRecorder.recordFailure(null, null, null, failReasonOf(e.getResultCode()));
            return Result.error(e.getResultCode());
        }

        DeviceInfoDTO deviceInfo = new DeviceInfoDTO();
        deviceInfo.setDeviceId(challenge.getDeviceId());
        deviceInfo.setMachineHint(challenge.getMachineHint());
        deviceInfo.setDeviceName(challenge.getDeviceName());
        deviceInfo.setIp(challenge.getIp());
        deviceInfo.setUserAgent(challenge.getUserAgent());

        User user = userMapper.selectById(challenge.getUserId());
        if (user == null) {
            loginLogRecorder.recordFailure(null, challenge.getPhone(), deviceInfo,
                    LoginLogRecorder.USER_NOT_EXIST);
            return Result.error(ResultCode.USER_NOT_EXIST);
        }
        if (user.getStatus() != null && user.getStatus() == 0) {
            loginLogRecorder.recordFailure(user.getId(), user.getPhone(), deviceInfo,
                    LoginLogRecorder.ACCOUNT_DISABLED);
            return Result.error(ResultCode.ACCOUNT_BANNED);
        }

        return createSessionAndToken(user, deviceInfo, "new_device_verified");
    }

    @Override
    public Result<String> resendDeviceCode(String challengeId) {
        try {
            loginChallengeService.resend(challengeId);
            return Result.success("验证码已重新发送", null);
        } catch (ChallengeException e) {
            return Result.error(e.getResultCode());
        }
    }

    @Override
    @Transactional
    public Result<String> logout(String sessionId) {
        userSessionMapper.update(null,
                new UpdateWrapper<UserSession>()
                        .set("status", 0)
                        .set("revoked_at", LocalDateTime.now())
                        .set("revoke_reason", "logout")
                        .eq("session_id", sessionId)
                        .eq("status", 1));
        return Result.success("登出成功", null);
    }

    private Result<LoginVO> createSessionAndToken(User user, DeviceInfoDTO deviceInfo, String revokeReason) {
        LocalDateTime now = LocalDateTime.now();
        LocalDateTime expireTime = now.plusHours(24);
        String sessionId = UUID.randomUUID().toString();
        String deviceId = resolveDeviceId(deviceInfo);
        String machineHint = deviceInfo.getMachineHint() == null ? "" : deviceInfo.getMachineHint();

        // 单设备：撤销该用户所有活跃会话
        List<UserSession> activeSessions = findActiveSessions(user.getId());
        for (UserSession active : activeSessions) {
            userSessionMapper.update(null,
                    new UpdateWrapper<UserSession>()
                            .set("status", 0)
                            .set("revoked_at", now)
                            .set("revoke_reason", revokeReason)
                            .eq("session_id", active.getSessionId())
                            .eq("status", 1));
        }

        UserSession session = new UserSession()
                .setSessionId(sessionId)
                .setUserId(user.getId())
                .setDeviceId(deviceId)
                .setMachineHint(machineHint)
                .setDeviceName(deviceInfo.getDeviceName())
                .setIp(deviceInfo.getIp())
                .setUserAgent(deviceInfo.getUserAgent())
                .setStatus(1)
                .setLoginTime(now)
                .setLastActiveTime(now)
                .setExpireTime(expireTime);

        userSessionMapper.insert(session);

        user.setLastLoginTime(now);
        userMapper.updateById(user);

        String token = jwTUtils.generateToken(user.getId(), user.getUsername(), sessionId, deviceId);
        loginLogRecorder.recordSuccess(user.getId(), user.getPhone(), deviceInfo);
        log.info("用户登录成功 userId={}, sessionId={}", user.getId(), sessionId);

        return Result.success(LoginVO.builder()
                .token(token)
                .sessionId(sessionId)
                .userId(user.getId())
                .username(user.getUsername())
                .role(user.getRole())
                .status(user.getStatus())
                .build());
    }

    private String failReasonOf(ResultCode resultCode) {
        return switch (resultCode) {
            case SMS_CODE_ERROR -> LoginLogRecorder.SMS_CODE_INVALID;
            case SMS_CODE_EXPIRED -> LoginLogRecorder.SMS_CODE_EXPIRED;
            case CHALLENGE_NOT_EXIST -> LoginLogRecorder.CHALLENGE_NOT_EXIST;
            default -> resultCode.getMessage();
        };
    }

    private List<UserSession> findActiveSessions(Long userId) {
        return userSessionMapper.selectList(
                new QueryWrapper<UserSession>()
                        .eq("user_id", userId)
                        .eq("status", 1)
        );
    }

    private String resolveDeviceId(DeviceInfoDTO deviceInfo) {
        String deviceId = deviceInfo.getDeviceId();
        if (deviceId == null || deviceId.isBlank()) {
            return "unknown";
        }
        return deviceId;
    }

    private String maskPhone(String phone) {
        if (phone == null || phone.length() < 7) {
            return phone;
        }
        return phone.substring(0, 3) + "****" + phone.substring(phone.length() - 4);
    }
}
