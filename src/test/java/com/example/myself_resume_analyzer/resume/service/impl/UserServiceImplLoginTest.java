package com.example.myself_resume_analyzer.resume.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.dto.LoginRequestDTO;
import com.example.myself_resume_analyzer.resume.entity.User;
import com.example.myself_resume_analyzer.resume.mapper.UserMapper;
import com.example.myself_resume_analyzer.resume.service.LoginLogRecorder;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class UserServiceImplLoginTest {

    private UserMapper userMapper;
    private LoginLogRecorder loginLogRecorder;
    private UserServiceImpl userService;

    @BeforeEach
    void setUp() {
        userMapper = mock(UserMapper.class);
        loginLogRecorder = mock(LoginLogRecorder.class);
        userService = new UserServiceImpl();
        ReflectionTestUtils.setField(userService, "userMapper", userMapper);
        ReflectionTestUtils.setField(userService, "loginLogRecorder", loginLogRecorder);
    }

    @Test
    void historicalPlaintextPasswordIsRejectedNotUpgraded() {
        User legacy = user(1L, "demo", "123456");
        when(userMapper.selectOne(any(Wrapper.class))).thenReturn(legacy);

        Result<?> result = userService.login(request("123456"), new DeviceInfoDTO());

        assertEquals(ResultCode.PASSWORD_ERROR.getCode(), result.getCode());
        verify(loginLogRecorder).recordFailure(eq(1L), eq("13800138000"), any(DeviceInfoDTO.class),
                eq(LoginLogRecorder.PASSWORD_ERROR));
    }

    @Test
    void disabledDemoAccountIsRejectedBeforePasswordCheck() {
        User legacy = user(2L, "demo", "123456");
        legacy.setStatus(0);
        when(userMapper.selectOne(any(Wrapper.class))).thenReturn(legacy);

        Result<?> result = userService.login(request("123456"), new DeviceInfoDTO());

        assertEquals(ResultCode.ACCOUNT_BANNED.getCode(), result.getCode());
        verify(loginLogRecorder).recordFailure(eq(2L), eq("13800138000"), any(DeviceInfoDTO.class),
                eq(LoginLogRecorder.ACCOUNT_DISABLED));
    }

    private static User user(Long id, String username, String password) {
        User u = new User();
        u.setId(id);
        u.setUsername(username);
        u.setPassword(password);
        u.setPhone("13800138000");
        u.setEmail("demo@example.com");
        u.setStatus(1);
        return u;
    }

    private static LoginRequestDTO request(String password) {
        LoginRequestDTO dto = new LoginRequestDTO();
        dto.setPhone("13800138000");
        dto.setPassword(password);
        return dto;
    }
}
