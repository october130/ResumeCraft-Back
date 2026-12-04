package com.example.myself_resume_analyzer.resume.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.experimental.Accessors;

import java.io.Serializable;
import java.time.LocalDateTime;

@Data
@EqualsAndHashCode(callSuper = false)
@Accessors(chain = true)
@TableName("login_log")
public class LoginLog implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 用户ID（失败时可能为空） */
    private Long userId;

    private String phone;

    /** 浏览器级设备ID */
    private String deviceId;

    /** 机器级指纹哈希 */
    private String machineHint;

    private String ip;

    private String userAgent;

    /** 结果：1成功 0失败 */
    private Integer result;

    /** 失败原因，中文文案：用户不存在/账号已禁用/密码错误/短信验证码错误 等 */
    private String failReason;

    /** 风险等级：0正常 1可疑 */
    private Integer riskLevel;

    private LocalDateTime loginTime;
}
