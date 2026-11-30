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
@TableName("user_session")
public class UserSession implements Serializable {

    @TableId(type = IdType.AUTO)
    private Long id;

    /** 会话ID，JWT 的 jti */
    private String sessionId;

    private Long userId;

    /** 浏览器级设备ID */
    private String deviceId;

    /** 设备名称，如 Chrome on Windows */
    private String deviceName;

    private String ip;

    /** 机器级指纹哈希，跨浏览器识别同一台电脑 */
    private String machineHint;

    private String userAgent;

    /** refresh token 的哈希，不存明文 */
    private String refreshTokenHash;

    /** 1活跃 0已撤销 2已过期 */
    private Integer status;

    private LocalDateTime loginTime;

    private LocalDateTime lastActiveTime;

    private LocalDateTime expireTime;

    private LocalDateTime revokedAt;

    /** 撤销原因：logout/new_device_login/admin_kick/password_change */
    private String revokeReason;

    private LocalDateTime createTime;

    private LocalDateTime updateTime;
}
