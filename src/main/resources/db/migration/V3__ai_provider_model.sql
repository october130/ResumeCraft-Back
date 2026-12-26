-- =====================================================
-- V3：多模型 Provider / Model 配置表
-- 说明：API Key 必须在运行时加密后写入，因此本文件不插入种子数据
-- 注意：本文件不包含 CREATE DATABASE / USE / DROP TABLE / DELIMITER
-- =====================================================

CREATE TABLE `ai_provider` (
    `id`                BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `provider_code`     VARCHAR(32)  NOT NULL COMMENT '唯一编码：dashscope/deepseek/kimi/openai/ollama/custom',
    `provider_name`     VARCHAR(64)  NOT NULL COMMENT '显示名称',
    `protocol`          VARCHAR(32)  NOT NULL DEFAULT 'OPENAI_COMPATIBLE' COMMENT '协议，本轮仅 OPENAI_COMPATIBLE',
    `base_url`          VARCHAR(500) NOT NULL COMMENT 'OpenAI 兼容 base_url，建议以 /v1 结尾',
    `api_key_encrypted` VARCHAR(512) DEFAULT NULL COMMENT 'AES-GCM 加密后的 API Key，禁止明文',
    `api_key_hint`      VARCHAR(16)  DEFAULT NULL COMMENT 'Key 末 4 位，仅用于脱敏展示',
    `enabled`           TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1是 0否',
    `sort`              INT          NOT NULL DEFAULT 0 COMMENT '排序，越小越靠前',
    `remark`            VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `last_test_time`    DATETIME     DEFAULT NULL COMMENT '最近连通性测试时间',
    `last_test_success` TINYINT      DEFAULT NULL COMMENT '最近测试结果：1成功 0失败',
    `last_test_error`   VARCHAR(500) DEFAULT NULL COMMENT '最近测试失败原因（脱敏）',
    `create_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`       DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ai_provider_code` (`provider_code`),
    KEY `idx_ai_provider_enabled_sort` (`enabled`, `sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI Provider 配置表';

CREATE TABLE `ai_model` (
    `id`              BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
    `provider_id`     BIGINT       NOT NULL COMMENT '所属 provider ID',
    `model_name`      VARCHAR(128) NOT NULL COMMENT '上游模型标识，如 qwen-plus',
    `display_name`    VARCHAR(128) DEFAULT NULL COMMENT '显示名称',
    `temperature`     DECIMAL(3,2) DEFAULT 0.70 COMMENT '温度，0.00-2.00',
    `max_tokens`      INT          DEFAULT 2048 COMMENT '最大输出 token',
    `top_p`           DECIMAL(3,2) DEFAULT NULL COMMENT 'top_p，可空',
    `supports_stream` TINYINT      NOT NULL DEFAULT 1 COMMENT '是否支持流式：1是 0否',
    `supports_tool`   TINYINT      NOT NULL DEFAULT 0 COMMENT '是否支持工具调用：1是 0否',
    `supports_vision` TINYINT      NOT NULL DEFAULT 0 COMMENT '是否支持视觉：1是 0否',
    `enabled`         TINYINT      NOT NULL DEFAULT 1 COMMENT '是否启用：1是 0否',
    `is_default`      TINYINT      NOT NULL DEFAULT 0 COMMENT '是否全局默认：1是 0否（应用层保证唯一）',
    `sort`            INT          NOT NULL DEFAULT 0 COMMENT '排序，越小越靠前',
    `remark`          VARCHAR(255) DEFAULT NULL COMMENT '备注',
    `create_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP COMMENT '创建时间',
    `update_time`     DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP COMMENT '更新时间',
    PRIMARY KEY (`id`),
    UNIQUE KEY `uk_ai_model_provider_model` (`provider_id`, `model_name`),
    KEY `idx_ai_model_provider_enabled` (`provider_id`, `enabled`),
    KEY `idx_ai_model_default` (`is_default`, `enabled`),
    KEY `idx_ai_model_sort` (`sort`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_unicode_ci COMMENT='AI 模型配置表';
