-- Run only against an isolated development database. Bind @demo_bcrypt before execution.
-- A phone collision aborts the insert. Execute in a client that stops on SQL errors.
INSERT INTO `user` (username, password, email, phone)
SELECT 'demo', @demo_bcrypt, 'demo@example.com', '13800138000'
WHERE @demo_bcrypt REGEXP '^[$]2[aby][$][0-9]{2}[$][./A-Za-z0-9]{53}$';
SET @demo_id = IF(ROW_COUNT() = 1, LAST_INSERT_ID(), NULL);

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
WHERE u.id = @demo_id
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
WHERE r.file_md5 = 'seed-demo-resume-md5' AND r.user_id = @demo_id
  AND NOT EXISTS (
      SELECT 1 FROM `resume_evaluation` e WHERE e.resume_id = r.id
  );
