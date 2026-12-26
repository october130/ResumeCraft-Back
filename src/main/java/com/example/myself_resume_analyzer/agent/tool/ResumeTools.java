package com.example.myself_resume_analyzer.agent.tool;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.service.KnowledgeBaseService;
import com.example.myself_resume_analyzer.interview.entity.Answer;
import com.example.myself_resume_analyzer.interview.entity.Session;
import com.example.myself_resume_analyzer.interview.mapper.AnswerMapper;
import com.example.myself_resume_analyzer.interview.mapper.SessionMapper;
import com.example.myself_resume_analyzer.resume.entity.ResumeEvaluation;
import com.example.myself_resume_analyzer.resume.entity.ResumeRecord;
import com.example.myself_resume_analyzer.resume.mapper.ResumeEvaluationMapper;
import com.example.myself_resume_analyzer.resume.mapper.ResumeRecordMapper;
import com.example.myself_resume_analyzer.resume.service.ResumeService;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Component;

import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 职达 Agent 可调用的只读工具集合。
 *
 * <p>用户身份只从 {@link ToolContext} 读取，模型无法通过参数指定 userId；
 * 所有按 ID 查询的工具都会再次校验数据归属，避免越权读取其他用户的简历或面试记录。</p>
 */
@Slf4j
@Component
public class ResumeTools {

    /** ToolContext 中的用户 ID key，仅在本项目内部使用，不会发送给模型。 */
    public static final String USER_ID_KEY = "userId";

    /** 简历全文过长时截断，避免单次工具结果占用过多 token。 */
    private static final int MAX_RESUME_TEXT_LENGTH = 12000;
    private static final int MAX_JD_LENGTH = 2000;
    private static final int MAX_QUESTION_LENGTH = 1500;
    private static final int MAX_ANSWER_LENGTH = 2000;
    private static final int MAX_FEEDBACK_LENGTH = 1500;
    private static final int MAX_REFERENCE_LENGTH = 1500;
    private static final int MAX_KNOWLEDGE_SNIPPET_LENGTH = 1200;
    private static final int MAX_LIST_SIZE = 10;

    private static final DateTimeFormatter TIME_FORMATTER = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    @Resource
    private ResumeRecordMapper resumeRecordMapper;

    @Resource
    private ResumeEvaluationMapper resumeEvaluationMapper;

    @Resource
    private SessionMapper sessionMapper;

    @Resource
    private AnswerMapper answerMapper;

    @Resource
    private KnowledgeBaseService knowledgeBaseService;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private ResumeService resumeService;

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Tool(name = "get_my_resume",
            description = "获取当前登录用户一份简历的基本信息和解析出的简历全文。"
                    + "不传 resumeId 时返回最近上传的一份；用户明确提到某份简历时可传 list_my_resumes 返回的 resumeId。"
                    + "当用户询问简历内容、简历解析状态、目标岗位 JD 或需要基于简历回答时调用。")
    public Map<String, Object> getMyResume(
            @ToolParam(required = false, description = "简历 ID；不知道时不要传，默认取最近上传的简历") Long resumeId,
            ToolContext toolContext) {
        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return error("无法确定当前用户，请用户重新登录后再试");
        }

        ResumeRecord record = findOwnedResume(userId, resumeId);
        if (record == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("hasResume", false);
            if (resumeId != null) {
                result.put("message", "未找到该简历或无权访问");
            } else {
                result.put("message", "当前用户还没有上传过简历");
            }
            return result;
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("hasResume", true);
        result.put("resumeId", record.getId());
        result.put("fileName", record.getFileName());
        result.put("fileType", record.getFileType());
        result.put("parseStatus", record.getParseStatus());
        result.put("parseStatusText", parseStatusText(record.getParseStatus()));
        result.put("uploadTime", formatTime(record.getCreateTime()));

        String targetJd = record.getTargetJd();
        if (targetJd != null && !targetJd.isBlank()) {
            result.put("targetJd", truncate(targetJd, MAX_JD_LENGTH));
        }

        String resumeText = record.getResumeText();
        if (resumeText != null && !resumeText.isBlank()) {
            boolean truncated = resumeText.length() > MAX_RESUME_TEXT_LENGTH;
            result.put("resumeText", truncate(resumeText, MAX_RESUME_TEXT_LENGTH));
            if (truncated) {
                result.put("resumeTextTruncated", true);
            }
        } else if (record.getParseStatus() != null && record.getParseStatus() != 2) {
            result.put("message", "简历尚未解析完成，暂时没有简历正文");
        } else {
            result.put("message", "简历解析结果为空");
        }
        return result;
    }

    @Tool(name = "list_my_resumes",
            description = "列出当前登录用户最近上传的简历（最多 10 份），包含 resumeId、文件名、解析状态、上传时间和最新评分。"
                    + "当用户询问自己有哪些简历、哪份简历评分最高、需要指定某份简历时调用。")
    public Map<String, Object> listMyResumes(ToolContext toolContext) {
        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return error("无法确定当前用户，请用户重新登录后再试");
        }

        List<ResumeRecord> records = resumeRecordMapper.selectList(new QueryWrapper<ResumeRecord>()
                .eq("user_id", userId)
                .orderByDesc("create_time")
                .last("LIMIT " + MAX_LIST_SIZE));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("hasResume", !records.isEmpty());
        if (records.isEmpty()) {
            result.put("message", "当前用户还没有上传过简历");
            return result;
        }

        List<Map<String, Object>> resumes = new ArrayList<>();
        for (ResumeRecord record : records) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("resumeId", record.getId());
            item.put("fileName", record.getFileName());
            item.put("fileType", record.getFileType());
            item.put("parseStatus", record.getParseStatus());
            item.put("parseStatusText", parseStatusText(record.getParseStatus()));
            item.put("uploadTime", formatTime(record.getCreateTime()));
            ResumeEvaluation latest = latestEvaluation(record.getId(), userId);
            item.put("latestScore", latest == null ? null : latest.getOverallScore());
            resumes.add(item);
        }
        result.put("count", resumes.size());
        result.put("resumes", resumes);
        return result;
    }

    @Tool(name = "get_my_resume_evaluation",
            description = "获取当前登录用户某份简历的最新 AI 评估结果，包含总分、各维度分数、摘要、优点和改进建议。"
                    + "当用户询问简历得分、评估报告、简历哪里需要改进时调用；不传 resumeId 时使用最近上传的简历。")
    public Map<String, Object> getMyResumeEvaluation(
            @ToolParam(required = false, description = "简历 ID；不传默认使用最近上传的简历") Long resumeId,
            ToolContext toolContext) {
        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return error("无法确定当前用户，请用户重新登录后再试");
        }

        ResumeRecord record = findOwnedResume(userId, resumeId);
        if (record == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("hasEvaluation", false);
            result.put("message", resumeId == null
                    ? "当前用户还没有上传过简历" : "未找到该简历或无权访问");
            return result;
        }

        ResumeEvaluation evaluation = latestEvaluation(record.getId(), userId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resumeId", record.getId());
        result.put("fileName", record.getFileName());
        if (evaluation == null) {
            result.put("hasEvaluation", false);
            result.put("message", "该简历还没有评估结果");
            return result;
        }

        result.put("hasEvaluation", true);
        result.put("evaluationId", evaluation.getId());
        result.put("overallScore", evaluation.getOverallScore());
        result.put("contentScore", evaluation.getContentScore());
        result.put("structureScore", evaluation.getStructureScore());
        result.put("skillMatchScore", evaluation.getSkillMatchScore());
        result.put("expressionScore", evaluation.getExpressionScore());
        result.put("projectScore", evaluation.getProjectScore());
        result.put("summary", evaluation.getSummary());
        result.put("strengths", parseJsonSafe(evaluation.getStrengthsJson()));
        result.put("suggestions", parseJsonSafe(evaluation.getSuggestionsJson()));
        result.put("analyzedAt", formatTime(evaluation.getAnalyzedAt()));
        return result;
    }

    @Tool(name = "list_my_interviews",
            description = "列出当前登录用户最近的 AI 面试记录（最多 10 场），包含 sessionId、技能方向、难度、状态、评估状态、总分和时间。"
                    + "当用户询问面试记录、面试成绩、最近面试情况时需要先调用。")
    public Map<String, Object> listMyInterviews(ToolContext toolContext) {
        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return error("无法确定当前用户，请用户重新登录后再试");
        }

        List<Session> sessions = sessionMapper.selectList(new QueryWrapper<Session>()
                .eq("user_id", userId)
                .orderByDesc("created_at")
                .last("LIMIT " + MAX_LIST_SIZE));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("hasInterview", !sessions.isEmpty());
        if (sessions.isEmpty()) {
            result.put("message", "当前用户还没有面试记录");
            return result;
        }

        List<Map<String, Object>> interviews = new ArrayList<>();
        for (Session session : sessions) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("sessionId", session.getSessionId());
            item.put("skillId", session.getSkillId());
            item.put("difficulty", session.getDifficulty());
            item.put("totalQuestions", session.getTotalQuestions());
            item.put("status", session.getStatus());
            item.put("statusText", interviewStatusText(session.getStatus()));
            item.put("evaluateStatus", session.getEvaluateStatus());
            item.put("overallScore", session.getOverallScore());
            item.put("createdAt", formatTime(session.getCreatedAt()));
            item.put("completedAt", formatTime(session.getCompletedAt()));
            interviews.add(item);
        }
        result.put("count", interviews.size());
        result.put("interviews", interviews);
        return result;
    }

    @Tool(name = "get_interview_detail",
            description = "获取当前登录用户某场面试的详细报告，包含逐题题目、用户作答、得分、反馈、参考答案，以及总体评价、优势和改进建议。"
                    + "只能查询当前用户自己的面试，sessionId 必须来自 list_my_interviews 的返回结果。")
    public Map<String, Object> getInterviewDetail(
            @ToolParam(description = "面试会话 ID（sessionId），可从 list_my_interviews 获取") String sessionId,
            ToolContext toolContext) {
        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return error("无法确定当前用户，请用户重新登录后再试");
        }
        if (sessionId == null || sessionId.isBlank()) {
            return error("sessionId 不能为空");
        }

        Session session = sessionMapper.selectOne(new QueryWrapper<Session>()
                .eq("session_id", sessionId.trim())
                .eq("user_id", userId)
                .last("LIMIT 1"));
        if (session == null) {
            Map<String, Object> result = new LinkedHashMap<>();
            result.put("found", false);
            result.put("message", "未找到该面试记录或无权访问");
            return result;
        }

        List<Answer> answers = answerMapper.selectList(new QueryWrapper<Answer>()
                .eq("session_id", session.getSessionId())
                .orderByAsc("question_index"));

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("found", true);
        result.put("sessionId", session.getSessionId());
        result.put("skillId", session.getSkillId());
        result.put("difficulty", session.getDifficulty());
        result.put("status", session.getStatus());
        result.put("statusText", interviewStatusText(session.getStatus()));
        result.put("evaluateStatus", session.getEvaluateStatus());
        result.put("overallScore", session.getOverallScore());
        result.put("overallFeedback", truncate(session.getOverallFeedback(), MAX_FEEDBACK_LENGTH));
        result.put("strengths", parseJsonSafe(session.getStrengthsJson()));
        result.put("improvements", parseJsonSafe(session.getImprovementsJson()));
        result.put("createdAt", formatTime(session.getCreatedAt()));
        result.put("completedAt", formatTime(session.getCompletedAt()));

        List<Map<String, Object>> answerList = new ArrayList<>();
        for (Answer answer : answers) {
            Map<String, Object> item = new LinkedHashMap<>();
            item.put("questionIndex", answer.getQuestionIndex());
            item.put("category", answer.getCategory());
            item.put("question", truncate(answer.getQuestion(), MAX_QUESTION_LENGTH));
            item.put("userAnswer", truncate(answer.getUserAnswer(), MAX_ANSWER_LENGTH));
            item.put("score", answer.getScore());
            item.put("feedback", truncate(answer.getFeedback(), MAX_FEEDBACK_LENGTH));
            item.put("referenceAnswer", truncate(answer.getReferenceAnswer(), MAX_REFERENCE_LENGTH));
            answerList.add(item);
        }
        result.put("answers", answerList);
        return result;
    }

    @Tool(name = "search_career_knowledge",
            description = "从「职达」知识库检索岗位 JD 和面试题库资料。"
                    + "当用户询问岗位要求、技能匹配、面试常考问题、学习路线等通用求职知识时调用。")
    public Map<String, Object> searchCareerKnowledge(
            @ToolParam(description = "要检索的问题或关键词，使用自然语言") String query) {
        if (query == null || query.isBlank()) {
            return error("检索关键词不能为空");
        }
        try {
            List<Document> documents = knowledgeBaseService.search(query.trim(), 4);
            Map<String, Object> result = new LinkedHashMap<>();
            List<Map<String, Object>> items = new ArrayList<>();
            for (Document document : documents) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("content", truncate(document.getText(), MAX_KNOWLEDGE_SNIPPET_LENGTH));
                item.put("score", document.getScore());
                Map<String, Object> metadata = new LinkedHashMap<>();
                if (document.getMetadata() != null) {
                    copyMetadata(document.getMetadata(), metadata, "type");
                    copyMetadata(document.getMetadata(), metadata, "skill");
                    copyMetadata(document.getMetadata(), metadata, "difficulty");
                }
                item.put("metadata", metadata);
                items.add(item);
            }
            result.put("count", items.size());
            result.put("documents", items);
            return result;
        } catch (Exception e) {
            log.warn("Agent 知识库检索失败, query={}", truncate(query, 100), e);
            return error("知识库检索暂时不可用，请根据已知信息回答或提示用户稍后再试");
        }
    }

    @Tool(name = "reanalyze_my_resume",
            description = "重新解析并评估当前登录用户的一份简历（会触发真实的重新解析与 AI 评分，属于写操作）。"
                    + "仅支持解析失败状态（parseStatus=3）的简历；只有用户明确要求重新分析某份简历时才可调用，否则先向用户确认。")
    public Map<String, Object> reanalyzeMyResume(
            @ToolParam(required = false, description = "简历 ID；不知道时不要传，默认取最近上传的简历") Long resumeId,
            ToolContext toolContext) {
        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return error("无法确定当前用户，请用户重新登录后再试");
        }
        ResumeRecord record = findOwnedResume(userId, resumeId);
        if (record == null) {
            return error(resumeId == null ? "当前用户还没有上传过简历" : "未找到该简历或无权访问");
        }

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("resumeId", record.getId());
        result.put("fileName", record.getFileName());
        result.put("parseStatus", record.getParseStatus());
        result.put("parseStatusText", parseStatusText(record.getParseStatus()));
        if (record.getParseStatus() == null || record.getParseStatus() != 3) {
            result.put("success", false);
            result.put("message", "只有解析失败状态的简历才可以重新分析");
            return result;
        }

        // 幂等/防重复提交：同一简历 2 分钟内只允许提交一次重新分析
        String lockKey = "agent:reanalyze:lock:" + record.getId();
        boolean acquired = true;
        try {
            acquired = Boolean.TRUE.equals(stringRedisTemplate.opsForValue()
                    .setIfAbsent(lockKey, String.valueOf(userId), Duration.ofMinutes(2)));
        } catch (Exception e) {
            log.warn("获取简历重新分析幂等锁失败，降级放行, resumeId={}", record.getId(), e);
        }
        if (!acquired) {
            result.put("success", false);
            result.put("message", "该简历已提交过重新分析，请稍后刷新查看结果");
            return result;
        }

        try {
            Result<String> reanalyzeResult = resumeService.reanalyze(record.getId(), userId);
            boolean success = reanalyzeResult != null
                    && reanalyzeResult.getCode() == ResultCode.SUCCESS.getCode();
            if (!success) {
                releaseLock(lockKey);
            }
            result.put("success", success);
            if (reanalyzeResult == null) {
                result.put("message", "重新分析提交失败，请稍后重试");
            } else if (success) {
                result.put("message", reanalyzeResult.getData() != null
                        ? reanalyzeResult.getData() : "已开始重新分析，请稍后查看结果");
            } else {
                result.put("message", reanalyzeResult.getMessage());
            }
            return result;
        } catch (Exception e) {
            releaseLock(lockKey);
            log.warn("Agent 触发简历重新分析失败, resumeId={}, userId={}", record.getId(), userId, e);
            return error("重新分析提交失败，请稍后重试");
        }
    }

    private void releaseLock(String key) {
        try {
            stringRedisTemplate.delete(key);
        } catch (Exception ignored) {
            // 幂等锁会自然过期
        }
    }

    private ResumeRecord findOwnedResume(Long userId, Long resumeId) {
        if (resumeId != null) {
            ResumeRecord record = resumeRecordMapper.selectById(resumeId);
            if (record == null || !userId.equals(record.getUserId())) {
                return null;
            }
            return record;
        }
        return resumeRecordMapper.selectOne(new QueryWrapper<ResumeRecord>()
                .eq("user_id", userId)
                .orderByDesc("create_time")
                .last("LIMIT 1"));
    }

    private ResumeEvaluation latestEvaluation(Long resumeId, Long userId) {
        return resumeEvaluationMapper.selectOne(new QueryWrapper<ResumeEvaluation>()
                .eq("resume_id", resumeId)
                .eq("user_id", userId)
                .orderByDesc("analyzed_at")
                .orderByDesc("id")
                .last("LIMIT 1"));
    }

    private Long resolveUserId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object value = toolContext.getContext().get(USER_ID_KEY);
        if (value instanceof Number number) {
            return number.longValue();
        }
        if (value instanceof String text && !text.isBlank()) {
            try {
                return Long.parseLong(text);
            } catch (NumberFormatException ignored) {
                return null;
            }
        }
        return null;
    }

    private Object parseJsonSafe(String json) {
        if (json == null || json.isBlank()) {
            return new ArrayList<>();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<Object>() {
            });
        } catch (Exception e) {
            return json;
        }
    }

    private void copyMetadata(Map<String, Object> source, Map<String, Object> target, String key) {
        Object value = source.get(key);
        if (value != null) {
            target.put(key, value);
        }
    }

    private String parseStatusText(Integer status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case 0 -> "待解析";
            case 1 -> "解析中";
            case 2 -> "解析完成";
            case 3 -> "解析失败";
            default -> "未知";
        };
    }

    private String interviewStatusText(String status) {
        if (status == null) {
            return "未知";
        }
        return switch (status) {
            case "CREATED" -> "已创建";
            case "IN_PROGRESS" -> "进行中";
            case "COMPLETED" -> "已完成待评估";
            case "EVALUATED" -> "已评估";
            default -> status;
        };
    }

    private String formatTime(LocalDateTime time) {
        return time == null ? null : TIME_FORMATTER.format(time);
    }

    private String truncate(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        return text.length() <= maxLength ? text : text.substring(0, maxLength);
    }

    private Map<String, Object> error(String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("error", message);
        return result;
    }
}
