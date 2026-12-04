-- =====================================================
-- 修复 auth_session_tables.sql 在 Windows 默认 GBK 客户端下
-- 执行导致的中文表注释 / 列注释乱码
-- 执行：
--   mysql --default-character-set=utf8mb4 -uroot -proot -D resume_analyzer < auth_session_tables_fix_comments.sql
-- =====================================================

SET NAMES utf8mb4;
USE resume_analyzer;

-- 1. user 表新增列的中文注释
ALTER TABLE `user`
    MODIFY COLUMN `role` VARCHAR(20) NOT NULL DEFAULT 'USER' COMMENT '角色：USER/ADMIN',
    MODIFY COLUMN `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1正常 0禁用',
    MODIFY COLUMN `last_login_time` DATETIME DEFAULT NULL COMMENT '最后登录时间';

-- 2. user_session 表注释
ALTER TABLE `user_session` COMMENT='用户登录会话表';

ALTER TABLE `user_session`
    MODIFY COLUMN `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    MODIFY COLUMN `session_id` VARCHAR(64) NOT NULL COMMENT '会话ID，JWT jti',
    MODIFY COLUMN `user_id` BIGINT NOT NULL COMMENT '用户ID',
    MODIFY COLUMN `device_id` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '浏览器级设备ID（前端 localStorage UUID）',
    MODIFY COLUMN `machine_hint` VARCHAR(64) NOT NULL DEFAULT '' COMMENT '机器级指纹哈希（跨浏览器识别同一台电脑）',
    MODIFY COLUMN `device_name` VARCHAR(128) DEFAULT NULL COMMENT '设备名称，如 Chrome on Windows',
    MODIFY COLUMN `ip` VARCHAR(64) DEFAULT NULL COMMENT '登录IP',
    MODIFY COLUMN `user_agent` VARCHAR(512) DEFAULT NULL COMMENT 'User-Agent',
    MODIFY COLUMN `refresh_token_hash` VARCHAR(128) DEFAULT NULL COMMENT 'refresh token 的哈希，不存明文',
    MODIFY COLUMN `status` TINYINT NOT NULL DEFAULT 1 COMMENT '状态：1活跃 0已撤销 2已过期',
    MODIFY COLUMN `login_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    MODIFY COLUMN `last_active_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '最后活跃时间',
    MODIFY COLUMN `expire_time` DATETIME NOT NULL COMMENT '会话过期时间（refresh 过期时间）',
    MODIFY COLUMN `revoked_at` DATETIME DEFAULT NULL COMMENT '撤销时间',
    MODIFY COLUMN `revoke_reason` VARCHAR(64) DEFAULT NULL COMMENT '撤销原因：登出(logout)/同机重登(same_device_relogin)/首次登录(new_device_login)/新设备验证(new_device_verified)/管理员踢下线(admin_kick)/修改密码(password_change)',
    MODIFY COLUMN `create_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    MODIFY COLUMN `update_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间';

-- 3. login_log 表注释
ALTER TABLE `login_log` COMMENT='登录日志表';

ALTER TABLE `login_log`
    MODIFY COLUMN `id` BIGINT NOT NULL AUTO_INCREMENT COMMENT '主键',
    MODIFY COLUMN `user_id` BIGINT DEFAULT NULL COMMENT '用户ID（失败时可能为空）',
    MODIFY COLUMN `phone` VARCHAR(20) DEFAULT NULL COMMENT '登录手机号',
    MODIFY COLUMN `device_id` VARCHAR(64) DEFAULT NULL COMMENT '浏览器级设备ID',
    MODIFY COLUMN `machine_hint` VARCHAR(64) DEFAULT NULL COMMENT '机器级指纹哈希',
    MODIFY COLUMN `ip` VARCHAR(64) DEFAULT NULL COMMENT '登录IP',
    MODIFY COLUMN `user_agent` VARCHAR(512) DEFAULT NULL COMMENT 'User-Agent',
    MODIFY COLUMN `result` TINYINT NOT NULL COMMENT '结果：1成功 0失败',
    MODIFY COLUMN `fail_reason` VARCHAR(128) DEFAULT NULL COMMENT '失败原因（中文）：用户不存在/账号已禁用/密码错误/短信验证码错误/短信验证码已过期/验证会话不存在',
    MODIFY COLUMN `risk_level` TINYINT NOT NULL DEFAULT 0 COMMENT '风险等级：0正常 1可疑',
    MODIFY COLUMN `login_time` DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间';
