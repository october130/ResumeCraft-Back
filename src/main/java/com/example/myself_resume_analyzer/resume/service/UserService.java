package com.example.myself_resume_analyzer.resume.service;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.resume.dto.DeviceInfoDTO;
import com.example.myself_resume_analyzer.resume.dto.LoginRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.RegisterRequestDTO;
import com.example.myself_resume_analyzer.resume.dto.VerifyDeviceRequestDTO;
import com.example.myself_resume_analyzer.resume.vo.LoginVO;

public interface UserService {
    Result<LoginVO> register(RegisterRequestDTO registerRequest);

    Result<LoginVO> login(LoginRequestDTO loginRequest, DeviceInfoDTO deviceInfo);

    Result<LoginVO> verifyDeviceLogin(VerifyDeviceRequestDTO request);

    Result<String> resendDeviceCode(String challengeId);

    Result<String> logout(String sessionId);


}
