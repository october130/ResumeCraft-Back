package com.example.myself_resume_analyzer.resume.controller;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.annotation.LoginRateLimit;
import com.example.myself_resume_analyzer.common.annotation.SmsSendRateLimit;
import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.dto.LoginRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.RegisterRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.ResendCodeRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.VerifyDeviceRequestDTO;
import com.example.myself_resume_analyzer.resume.service.UserService;
import com.example.myself_resume_analyzer.common.utils.JwTUtils;
import com.example.myself_resume_analyzer.common.sms.SmsSender;
import com.example.myself_resume_analyzer.resume.vo.LoginVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.web.bind.annotation.*;

import java.util.Random;
import java.util.concurrent.TimeUnit;

@RestController
@Slf4j
@RequestMapping("/api/user")
@Tag(name = "用户模块")
public class UserController {
    @Resource
    private UserService userService;
    @Resource
    private RedisTemplate redisTemplate;
    @Resource
    private JwTUtils jwTUtils;
    @Resource
    private SmsSender smsSender;

    @PostMapping("/register")
    @Operation(summary = "用户注册")
    public Result<LoginVO> register(@RequestBody RegisterRequestDTO registerRequest) {
        log.info("用户注册：phone={}", registerRequest.getPhone());
        return userService.register(registerRequest);
    }

    @PostMapping("/login")
    @LoginRateLimit
    @Operation(summary = "用户登录")
    public Result<LoginVO> login(@RequestBody LoginRequestDTO loginRequest,
                                 HttpServletRequest httpServletRequest) {
        log.info("用户登录：phone={}", loginRequest.getPhone());

        DeviceInfoDTO deviceInfo = new DeviceInfoDTO();

        String deviceId = httpServletRequest.getHeader("X-Device-Id");
        if (deviceId == null || deviceId.isBlank()) {
            deviceId = "unknown";
        }
        deviceInfo.setDeviceId(deviceId);

        deviceInfo.setMachineHint(httpServletRequest.getHeader("X-Machine-Hint"));
        deviceInfo.setDeviceName(httpServletRequest.getHeader("X-Device-Name"));
        deviceInfo.setUserAgent(httpServletRequest.getHeader("User-Agent"));

        String ip = httpServletRequest.getHeader("X-Forwarded-For");
        if (ip != null && !ip.isBlank()) {
            ip = ip.split(",")[0].trim();
        } else {
            ip = httpServletRequest.getRemoteAddr();
        }
        deviceInfo.setIp(ip);

        return userService.login(loginRequest, deviceInfo);
    }

    @PostMapping("/login/verify-device")
    @Operation(summary = "新设备短信验证登录")
    public Result<LoginVO> verifyDevice(@RequestBody VerifyDeviceRequestDTO request) {
        return userService.verifyDeviceLogin(request);
    }

    @PostMapping("/login/resend-code")
    @Operation(summary = "重新发送新设备登录验证码")
    public Result<String> resendCode(@RequestBody ResendCodeRequestDTO request) {
        return userService.resendDeviceCode(request.getChallengeId());
    }

    @PostMapping("/logout")
    @Operation(summary = "用户登出")
    public Result<String> logout(HttpServletRequest request) {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return Result.error(ResultCode.UNAUTHORIZED);
        }

        String token = authorization.substring(7);
        String sessionId = jwTUtils.getSessionIdFromToken(token);

        return userService.logout(sessionId);
    }
    @PostMapping("sms/send")
    @SmsSendRateLimit(limit = 20, windowSeconds = 60)
    @Operation(summary = "发送短信验证码")
    public  Result<String> sendSms(@RequestParam String phone) {
        Random random = new Random();
        String code = String.format("%04d", random.nextInt(10000));
        redisTemplate.opsForValue().set(
                "sms:code:" + phone,
                code,
                5,
                TimeUnit.MINUTES
        );
        smsSender.sendLoginCode(phone, code);
        return Result.success("验证码已经发送");
    }
}
