-- =====================================================
-- V2：统一面试评估状态
-- 1. 历史数据中 evaluate_status 为空时回填为 PENDING
-- 2. 列改为 NOT NULL DEFAULT 'PENDING'，与新状态机默认值保持一致
-- =====================================================

UPDATE `interview_session`
SET `evaluate_status` = 'PENDING'
WHERE `evaluate_status` IS NULL
   OR `evaluate_status` = '';

ALTER TABLE `interview_session`
    MODIFY COLUMN `evaluate_status` VARCHAR(20) NOT NULL DEFAULT 'PENDING'
    COMMENT '评估状态：PENDING/RUNNING/COMPLETED/FAILED';
