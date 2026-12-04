-- =====================================================
-- 认证 / 会话 / 登录日志表
-- 数据库：resume_analyzer
-- 说明：
--   1. user 表新增 role / status / last_login_time
--   2. 新增 user_session：登录会话，单设备登录的核心
--   3. 新增 login_log：登录审计
-- 执行方式：
--   mysql -uroot -proot -D resume_analyzer < auth_session_tables.sql
-- =====================================================

USE resume_analyzer;

-- Windows 默认客户端字符集可能是 GBK，显式声明 utf8mb4，避免中文注释乱码
SET NAMES utf8mb4;

-- ---------- 1. user 表扩展 ----------
DROP PROCEDURE IF EXISTS `add_user_auth_columns`;
DELIMITER $$
CREATE PROCEDURE `add_user_auth_columns`()
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'user'
          AND COLUMN_NAME = 'role'
    ) THEN
        ALTER TABLE `user`
            ADD COLUMN `role` VARCHAR(20) NOT NULL DEFAULT 'USER'
            COMMENT '角色：USER/ADMIN' AFTER `phone`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'user'
          AND COLUMN_NAME = 'status'
    ) THEN
        ALTER TABLE `user`
            ADD COLUMN `status` TINYINT NOT NULL DEFAULT 1
            COMMENT '状态：1正常 0禁用' AFTER `role`;
    END IF;

    IF NOT EXISTS (
        SELECT 1 FROM information_schema.COLUMNS
        WHERE TABLE_SCHEMA = DATABASE()
          AND TABLE_NAME = 'user'
          AND COLUMN_NAME = 'last_login_time'
    ) THEN
        ALTER TABLE `user`
            ADD COLUMN `last_login_time` DATETIME DEFAULT NULL
            COMMENT '最后登录时间' AFTER `status`;
    END IF;
END$$
DELIMITER ;

CALL `add_user_auth_columns`();
DROP PROCEDURE IF EXISTS `add_user_auth_columns`;

-- ---------- 2. 用户会话表 ----------
CREATE TABLE IF NOT EXISTS `user_session` (
    `id`                 BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `session_id`         VARCHAR(64)  NOT NULL                COMMENT '会话ID，JWT jti',
    `user_id`            BIGINT       NOT NULL                COMMENT '用户ID',
    `device_id`          VARCHAR(64)  NOT NULL DEFAULT ''     COMMENT '浏览器级设备ID（前端 localStorage UUID）',
    `machine_hint`       VARCHAR(64)  NOT NULL DEFAULT ''     COMMENT '机器级指纹哈希（跨浏览器识别同一台电脑）',
    `device_name`        VARCHAR(128) DEFAULT NULL            COMMENT '设备名称，如 Chrome on Windows',
    `ip`                 VARCHAR(64)  DEFAULT NULL            COMMENT '登录IP',
    `user_agent`         VARCHAR(512) DEFAULT NULL            COMMENT 'User-Agent',
    `refresh_token_hash` VARCHAR(128) DEFAULT NULL            COMMENT 'refresh token 的哈希，不存明文',
    `status`             TINYINT      NOT NULL DEFAULT 1      COMMENT '状态：1活跃 0已撤销 2已过期',
    `login_time`         DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    `last_active_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最后活跃时间',
    `expire_time`        DATETIME     NOT NULL                COMMENT '会话过期时间（refresh 过期时间）',
    `revoked_at`         DATETIME     DEFAULT NULL            COMMENT '撤销时间',
    `revoke_reason`      VARCHAR(64)  DEFAULT NULL            COMMENT '撤销原因：登出(logout)/同机重登(same_device_relogin)/首次登录(new_device_login)/新设备验证(new_device_verified)/管理员踢下线(admin_kick)/修改密码(password_change)',
    `create_time`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`        DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_session_id` (`session_id`),
    KEY `idx_session_user_status` (`user_id`, `status`),
    KEY `idx_session_device` (`device_id`),
    KEY `idx_session_machine` (`machine_hint`),
    KEY `idx_session_expire` (`expire_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户登录会话表';

-- ---------- 3. 登录日志表 ----------
CREATE TABLE IF NOT EXISTS `login_log` (
    `id`            BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`       BIGINT       DEFAULT NULL            COMMENT '用户ID（失败时可能为空）',
    `phone`         VARCHAR(20)  DEFAULT NULL            COMMENT '登录手机号',
    `device_id`     VARCHAR(64)  DEFAULT NULL            COMMENT '浏览器级设备ID',
    `machine_hint`  VARCHAR(64)  DEFAULT NULL            COMMENT '机器级指纹哈希',
    `ip`            VARCHAR(64)  DEFAULT NULL            COMMENT '登录IP',
    `user_agent`    VARCHAR(512) DEFAULT NULL            COMMENT 'User-Agent',
    `result`        TINYINT      NOT NULL                COMMENT '结果：1成功 0失败',
    `fail_reason`   VARCHAR(128) DEFAULT NULL            COMMENT '失败原因（中文）：用户不存在/账号已禁用/密码错误/短信验证码错误/短信验证码已过期/验证会话不存在',
    `risk_level`    TINYINT      NOT NULL DEFAULT 0      COMMENT '风险等级：0正常 1可疑',
    `login_time`    DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    PRIMARY KEY (`id`),
    KEY `idx_login_user_time` (`user_id`, `login_time`),
    KEY `idx_login_phone_time` (`phone`, `login_time`),
    KEY `idx_login_ip_time` (`ip`, `login_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='登录日志表';
