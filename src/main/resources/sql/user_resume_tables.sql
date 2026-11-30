-- =====================================================
-- 用户 / 简历核心表
-- 数据库：resume_analyzer
-- 说明：当前注册/登录代码使用明文密码（BCrypt 暂未启用）
-- =====================================================

CREATE DATABASE IF NOT EXISTS resume_analyzer
    DEFAULT CHARACTER SET utf8mb4
    COLLATE utf8mb4_unicode_ci;

USE resume_analyzer;

-- 1. 用户表
CREATE TABLE IF NOT EXISTS `user` (
    `id`          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `username`    VARCHAR(50)  NOT NULL                COMMENT '用户名',
    `password`    VARCHAR(100) NOT NULL                COMMENT '密码（当前为明文，后续改 BCrypt）',
    `email`       VARCHAR(100) DEFAULT NULL            COMMENT '邮箱',
    `phone`       VARCHAR(20)  NOT NULL                COMMENT '手机号',
    `create_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time` DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_user_phone` (`phone`),
    KEY `idx_user_username` (`username`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='用户表';

-- 2. 简历记录表
CREATE TABLE IF NOT EXISTS `resume_record` (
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
CREATE TABLE IF NOT EXISTS `resume_evaluation` (
    `id`                 BIGINT   NOT NULL AUTO_INCREMENT COMMENT '主键',
    `resume_id`          BIGINT   NOT NULL                COMMENT '简历ID',
    `user_id`            BIGINT   NOT NULL                COMMENT '用户ID',
    `overall_score`      INT      DEFAULT NULL            COMMENT '总分 0-100',
    `content_score`      INT      DEFAULT NULL            COMMENT '内容完整性 0-25',
    `structure_score`    INT      DEFAULT NULL            COMMENT '结构清晰度 0-20',
    `skill_match_score`  INT      DEFAULT NULL            COMMENT '技能匹配度 0-25',
    `expression_score`   INT      DEFAULT NULL            COMMENT '表达专业性 0-15',
    `project_score`      INT      DEFAULT NULL            COMMENT '项目经验 0-15',
    `summary`            TEXT                              COMMENT '简历摘要',
    `strengths_json`     TEXT                              COMMENT '优点 JSON 数组',
    `suggestions_json`   TEXT                              COMMENT '改进建议 JSON 数组',
    `analyzed_at`        DATETIME DEFAULT NULL            COMMENT '分析时间',
    `create_time`        DATETIME NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    PRIMARY KEY (`id`),
    KEY `idx_eval_resume` (`resume_id`),
    KEY `idx_eval_user` (`user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='简历评估表';

-- =====================================================
-- 初始化数据
-- 演示账号：手机号 13800138000，密码 123456
-- =====================================================

INSERT INTO `user` (`username`, `password`, `email`, `phone`)
VALUES ('demo', '123456', 'demo@example.com', '13800138000')
ON DUPLICATE KEY UPDATE
    `username` = VALUES(`username`),
    `password` = VALUES(`password`),
    `email` = VALUES(`email`);

-- 示例简历记录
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

-- 示例评分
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
