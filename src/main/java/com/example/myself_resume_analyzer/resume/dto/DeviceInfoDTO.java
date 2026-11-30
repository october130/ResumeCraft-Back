package com.example.myself_resume_analyzer.resume.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.Data;

@Data
@Schema(description = "登录校验参数收集")
public class DeviceInfoDTO {

    @Schema(description = "浏览器设备级ID")
    private String deviceId;

    @Schema(description = "机器级哈希指纹")
    private String machineHint;

    @Schema(description = "登录浏览器设备名称")
    private String deviceName;

    @Schema(description = "登录时 IP 地址")
    private String ip;

    @Schema(description = "浏览器 User-Agent，服务端用来记录设备信息")
    private String userAgent;
}
