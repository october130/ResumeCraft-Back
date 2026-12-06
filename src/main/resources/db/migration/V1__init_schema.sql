-- =====================================================
-- V1：职达 Agent 初始表结构（全新数据库）
-- 已有数据库首次接入 Flyway 时会 baseline 到 V1，不会重复执行本文件
-- 注意：本文件不包含 CREATE DATABASE / USE / DROP TABLE / DELIMITER
-- =====================================================

-- 1. 用户表
CREATE TABLE `user` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`        VARCHAR(50)  NOT NULL                COMMENT '用户名',
    `password`        VARCHAR(100) NOT NULL                COMMENT '密码（BCrypt）',
    `email`           VARCHAR(100) DEFAULT NULL            COMMENT '邮箱',
    `phone`           VARCHAR(20)  NOT NULL                COMMENT '手机号',
    `role`            VARCHAR(20)  NOT NULL DEFAULT 'USER' COMMENT '角色：USER/ADMIN',
    `status`          TINYINT      NOT NULL DEFAULT 1      COMMENT '状态：1正常 0禁用',
    `last_login_time` DATETIME     DEFAULT NULL            COMMENT '最后登录时间',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_phone` (`phone`),
    KEY `idx_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

-- 2. 简历记录表
CREATE TABLE `resume_record` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`      BIGINT       NOT NULL                COMMENT '用户ID',
    `file_url`     VARCHAR(500) DEFAULT NULL            COMMENT '文件地址',
    `file_name`    VARCHAR(255) DEFAULT NULL            COMMENT '文件名',
    `file_size`    BIGINT       DEFAULT NULL            COMMENT '文件大小（字节）',
    `file_type`    VARCHAR(20)  DEFAULT NULL            COMMENT '文件类型：pdf/docx',
    `parse_status` INT          NOT NULL DEFAULT 0      COMMENT '解析状态：0待解析 1解析中 2已完成 3失败',
    `resume_text`  LONGTEXT                             COMMENT '简历文本',
    `target_jd`    LONGTEXT                             COMMENT '目标岗位JD',
    `file_md5`     VARCHAR(64)  DEFAULT NULL            COMMENT '文件MD5',
    `create_time`  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_resume_user` (`user_id`),
    KEY `idx_resume_md5` (`file_md5`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历记录表';

-- 3. 简历评估表
CREATE TABLE `resume_evaluation` (
    `id`                BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    `resume_id`         BIGINT   NOT NULL                COMMENT '简历ID',
    `user_id`           BIGINT   NOT NULL                COMMENT '用户ID',
    `overall_score`     INT      DEFAULT NULL            COMMENT '总分 0-100',
    `content_score`     INT      DEFAULT NULL            COMMENT '内容完整性 0-25',
    `structure_score`   INT      DEFAULT NULL            COMMENT '结构清晰度 0-20',
    `skill_match_score` INT      DEFAULT NULL            COMMENT '技能匹配度 0-25',
    `expression_score`  INT      DEFAULT NULL            COMMENT '表达专业性 0-15',
    `project_score`     INT      DEFAULT NULL            COMMENT '项目经验 0-15',
    `summary`           TEXT                             COMMENT '简历摘要',
    `strengths_json`    TEXT                             COMMENT '优点 JSON 数组',
    `suggestions_json`  TEXT                             COMMENT '改进建议 JSON 数组',
    `analyzed_at`       DATETIME DEFAULT NULL            COMMENT '分析时间',
    `create_time`       DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_eval_resume` (`resume_id`),
    KEY `idx_eval_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历评估表';

-- 4. 面试会话表
CREATE TABLE `interview_session` (
    `id`                BIGINT      NOT NULL AUTO_INCREMENT COMMENT '自增主键',
    `session_id`        VARCHAR(36) NOT NULL                COMMENT '会话UUID（对外标识）',
    `user_id`           BIGINT      NOT NULL                COMMENT '用户ID',
    `resume_id`         BIGINT      DEFAULT NULL            COMMENT '关联简历ID（可为空，支持无简历面试）',
    `skill_id`          VARCHAR(64) DEFAULT 'java-backend'  COMMENT '面试技能方向',
    `difficulty`        VARCHAR(16) DEFAULT 'mid'           COMMENT '难度级别：junior/mid/senior',
    `total_questions`   INT         DEFAULT 5               COMMENT '题目总数',
    `current_index`     INT         DEFAULT 0               COMMENT '当前题号（从0开始）',
    `status`            VARCHAR(20) DEFAULT 'CREATED'       COMMENT '面试状态：CREATED/IN_PROGRESS/COMPLETED/EVALUATED',
    `questions_json`    TEXT                                COMMENT '题目列表JSON',
    `overall_score`     INT         DEFAULT NULL            COMMENT '总分（0-100，评估后填充）',
    `overall_feedback`  TEXT                                COMMENT '总体评价',
    `strengths_json`    TEXT                                COMMENT '优势JSON数组',
    `improvements_json` TEXT                                COMMENT '改进建议JSON数组',
    `evaluate_status`   VARCHAR(20) NOT NULL DEFAULT 'PENDING' COMMENT '评估状态：PENDING/RUNNING/COMPLETED/FAILED',
    `evaluate_error`    VARCHAR(500) DEFAULT NULL           COMMENT '评估失败原因',
    `created_at`        DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `completed_at`      DATETIME    DEFAULT NULL            COMMENT '完成时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_session_id` (`session_id`),
    KEY `idx_user_created` (`user_id`, `created_at`),
    KEY `idx_resume_status` (`resume_id`, `status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='面试会话表';

-- 5. 面试答案表
CREATE TABLE `interview_answer` (
    `id`               BIGINT      NOT NULL AUTO_INCREMENT COMMENT '自增主键',
    `session_id`       VARCHAR(36) NOT NULL                COMMENT '关联会话ID',
    `question_index`   INT         NOT NULL                COMMENT '题号（从0开始）',
    `question`         TEXT                                COMMENT '题目内容',
    `category`         VARCHAR(50) DEFAULT NULL            COMMENT '题目类别：基础/框架/项目/算法',
    `user_answer`      TEXT                                COMMENT '用户回答',
    `score`            INT         DEFAULT NULL            COMMENT 'AI评分（0-100）',
    `feedback`         TEXT                                COMMENT 'AI反馈',
    `reference_answer` TEXT                                COMMENT 'AI参考答案',
    `key_points_json`  TEXT                                COMMENT '关键点JSON数组',
    `answered_at`      DATETIME    DEFAULT CURRENT_TIMESTAMP COMMENT '答题时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_session_question` (`session_id`, `question_index`),
    KEY `idx_session` (`session_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='面试答案表';

-- 6. 用户登录会话表
CREATE TABLE `user_session` (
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
    `expire_time`        DATETIME     NOT NULL                COMMENT '会话过期时间',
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

-- 7. 登录日志表
CREATE TABLE `login_log` (
    `id`           BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `user_id`      BIGINT       DEFAULT NULL            COMMENT '用户ID（失败时可能为空）',
    `phone`        VARCHAR(20)  DEFAULT NULL            COMMENT '登录手机号',
    `device_id`    VARCHAR(64)  DEFAULT NULL            COMMENT '浏览器级设备ID',
    `machine_hint` VARCHAR(64)  DEFAULT NULL            COMMENT '机器级指纹哈希',
    `ip`           VARCHAR(64)  DEFAULT NULL            COMMENT '登录IP',
    `user_agent`   VARCHAR(512) DEFAULT NULL            COMMENT 'User-Agent',
    `result`       TINYINT      NOT NULL                COMMENT '结果：1成功 0失败',
    `fail_reason`  VARCHAR(128) DEFAULT NULL            COMMENT '失败原因（中文）：用户不存在/账号已禁用/密码错误/短信验证码错误/短信验证码已过期/验证会话不存在',
    `risk_level`   TINYINT      NOT NULL DEFAULT 0      COMMENT '风险等级：0正常 1可疑',
    `login_time`   DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '登录时间',
    PRIMARY KEY (`id`),
    KEY `idx_login_user_time` (`user_id`, `login_time`),
    KEY `idx_login_phone_time` (`phone`, `login_time`),
    KEY `idx_login_ip_time` (`ip`, `login_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='登录日志表';

-- =====================================================
-- 初始化演示数据（密码 123456，首次登录后自动升级为 BCrypt）
-- =====================================================

INSERT INTO `user` (`username`, `password`, `email`, `phone`)
VALUES ('demo', '123456', 'demo@example.com', '13800138000')
ON DUPLICATE KEY UPDATE
    `username` = 'demo',
    `password` = '123456',
    `email` = 'demo@example.com';

INSERT INTO `resume_record`
    (`user_id`, `file_url`, `file_name`, `file_size`, `file_type`, `parse_status`, `resume_text`, `target_jd`, `file_md5`)
SELECT u.id,
       'local://demo-resume.pdf',
       'demo-resume.pdf',
       102400,
       'pdf',
       2,
       'Java 后端开发，熟悉 Spring Boot、MyBatis、Redis、MySQL，有微服务与 AI 应用项目经验。',
       'Java 后端开发工程师，要求熟悉 Spring Cloud、Redis、消息队列。',
       'seed-demo-resume-md5'
FROM `user` u
WHERE u.phone = '13800138000'
  AND NOT EXISTS (
      SELECT 1 FROM `resume_record` r WHERE r.file_md5 = 'seed-demo-resume-md5'
  );

INSERT INTO `resume_evaluation`
    (`resume_id`, `user_id`, `overall_score`, `content_score`, `structure_score`,
     `skill_match_score`, `expression_score`, `project_score`,
     `summary`, `strengths_json`, `suggestions_json`, `analyzed_at`)
SELECT r.id,
       r.user_id,
       82, 20, 16, 21, 13, 12,
       '整体结构清晰，技术栈与目标岗位匹配度较高，项目描述可以进一步量化。',
       '["技术栈匹配","项目经验真实","表达清晰"]',
       '["补充项目量化指标","突出微服务与 AI 结合","精简无关经历"]',
       NOW()
FROM `resume_record` r
WHERE r.file_md5 = 'seed-demo-resume-md5'
  AND NOT EXISTS (
      SELECT 1 FROM `resume_evaluation` e WHERE e.resume_id = r.id
  );
