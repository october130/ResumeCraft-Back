UPDATE user SET status = 0
WHERE phone = '13800138000' AND username = 'demo' AND email = 'demo@example.com';
UPDATE user_session s JOIN user u ON u.id = s.user_id
SET s.status = 0
WHERE u.phone = '13800138000' AND u.username = 'demo' AND u.email = 'demo@example.com'
  AND s.status = 1;

ALTER TABLE interview_session
    ADD COLUMN evaluate_owner VARCHAR(36),
    ADD COLUMN evaluate_until DATETIME,
    ADD COLUMN evaluate_dispatch_at DATETIME,
    ADD INDEX ix_evaluate_dispatch (status, evaluate_dispatch_at);
UPDATE interview_session SET evaluate_dispatch_at = CURRENT_TIMESTAMP
WHERE status = 'COMPLETED' AND evaluate_status <> 'COMPLETED';
