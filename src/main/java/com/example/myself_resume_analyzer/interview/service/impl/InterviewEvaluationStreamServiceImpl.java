package com.example.myself_resume_analyzer.interview.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.interview.entity.Answer;
import com.example.myself_resume_analyzer.interview.entity.Session;
import com.example.myself_resume_analyzer.interview.mapper.AnswerMapper;
import com.example.myself_resume_analyzer.interview.mapper.SessionMapper;
import com.example.myself_resume_analyzer.interview.service.InterviewEvaluationStreamService;
import com.example.myself_resume_analyzer.interview.state.EvaluationStatus;
import com.example.myself_resume_analyzer.interview.state.InterviewStatus;
import com.example.myself_resume_analyzer.interview.state.SessionStateMachine;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.util.List;

@Slf4j
@Service
public class InterviewEvaluationStreamServiceImpl implements InterviewEvaluationStreamService {

    @Resource
    private SessionMapper interviewSessionMapper;

    @Resource
    private AnswerMapper answerMapper;

    @Resource
    private ChatModel chatModel;

    @Resource
    private ObjectMapper objectMapper;

    @Resource
    private SessionStateMachine sessionStateMachine;

    @Override
    public void evaluate(String sessionId) {
        log.info("开始评估面试（Redis Stream 消费）, sessionId={}", sessionId);

        // 1. 查 session
        Session session = interviewSessionMapper.selectOne(
                new QueryWrapper<Session>().eq("session_id", sessionId)
        );
        if (session == null) {
            log.warn("session不存在, sessionId={}", sessionId);
            return;
        }

        // 2. 状态机校验：已评估 / 评估中 / 未答完的任务直接跳过（消息可安全 ACK）
        try {
            sessionStateMachine.assertCanEvaluate(session);
        } catch (IllegalStateException e) {
            log.info("跳过评估任务, sessionId={}, reason={}", sessionId, e.getMessage());
            return;
        }

        // 3. 原子抢占 RUNNING：只有 PENDING / FAILED（含历史空值）能改为 RUNNING，
        //    防止多个消费者重复评估同一会话
        int started = interviewSessionMapper.update(null, new UpdateWrapper<Session>()
                .eq("session_id", sessionId)
                .eq("status", InterviewStatus.COMPLETED.name())
                .and(w -> w.isNull("evaluate_status")
                        .or()
                        .in("evaluate_status", EvaluationStatus.PENDING.name(), EvaluationStatus.FAILED.name()))
                .set("evaluate_status", EvaluationStatus.RUNNING.name())
                .setSql("evaluate_error = NULL"));
        if (started == 0) {
            log.info("评估任务已被其他消费者处理，跳过, sessionId={}", sessionId);
            return;
        }
        session.setEvaluateStatus(EvaluationStatus.RUNNING.name());
        session.setEvaluateError(null);

        try {
            // 2. 查所有 answer
            List<Answer> answerList = answerMapper.selectList(
                    new QueryWrapper<Answer>()
                            .eq("session_id", sessionId)
                            .orderByAsc("question_index")
            );

            // 3. 拼接题目+回答文本
            StringBuilder sb = new StringBuilder();
            for (Answer answer : answerList) {
                sb.append("## 第").append(answer.getQuestionIndex() + 1).append("题：")
                  .append(answer.getQuestion()).append("\n");
                sb.append("候选人回答：").append(answer.getUserAnswer()).append("\n\n");
            }

            // 4. 读 prompt，替换占位符
            String systemPrompt = new String(
                    getClass().getResourceAsStream("/prompts/interview_evaluation_system.txt").readAllBytes(),
                    StandardCharsets.UTF_8
            );
            String userPrompt = new String(
                    getClass().getResourceAsStream("/prompts/interview_evaluation_user.txt").readAllBytes(),
                    StandardCharsets.UTF_8
            );
            userPrompt = userPrompt.replace("{skillId}", session.getSkillId())
                    .replace("{difficulty}", session.getDifficulty())
                    .replace("{questionsWithAnswers}", sb.toString());

            // 5. 调用 AI（Spring AI 方式）
            ChatClient chatClient = ChatClient.create(chatModel);
            String aiAnswer = chatClient.prompt()
                    .system(systemPrompt)
                    .user(userPrompt)
                    .call()
                    .content();

            if (aiAnswer == null) {
                throw new RuntimeException("AI评估返回为空");
            }

            // 6. 解析 JSON，清理 markdown 代码块
            aiAnswer = aiAnswer.trim();
            if (aiAnswer.startsWith("```json")) { aiAnswer = aiAnswer.substring(7); }
            if (aiAnswer.startsWith("```")) { aiAnswer = aiAnswer.substring(3); }
            if (aiAnswer.endsWith("```")) { aiAnswer = aiAnswer.substring(0, aiAnswer.length() - 3); }
            aiAnswer = aiAnswer.trim();

            JsonNode root = objectMapper.readTree(aiAnswer);

            // 7. 更新每道题的评分
            JsonNode scoresNode = root.get("scores");
            for (int i = 0; i < scoresNode.size(); i++) {
                JsonNode scoreNode = scoresNode.get(i);
                Answer answer = answerList.get(i);
                answer.setScore(scoreNode.get("score").asInt());
                answer.setFeedback(scoreNode.get("feedback").asText());
                answer.setReferenceAnswer(scoreNode.get("referenceAnswer").asText());
                answerMapper.updateById(answer);
            }

            // 8. 更新 session 总评
            session.setOverallScore(root.get("overallScore").asInt());
            session.setOverallFeedback(root.get("overallFeedback").asText());
            session.setStrengthsJson(objectMapper.writeValueAsString(root.get("strengths")));
            session.setImprovementsJson(objectMapper.writeValueAsString(root.get("improvements")));
            session.setStatus(InterviewStatus.EVALUATED.name());
            session.setEvaluateStatus(EvaluationStatus.COMPLETED.name());
            interviewSessionMapper.updateById(session);

            log.info("面试评估完成, sessionId={}, overallScore={}", sessionId, session.getOverallScore());

        } catch (Exception e) {
            log.error("面试评估失败, sessionId={}", sessionId, e);
            session.setEvaluateStatus(EvaluationStatus.FAILED.name());
            session.setEvaluateError(truncate(e.getMessage(), 500));
            interviewSessionMapper.updateById(session);

            // 抛出异常，让消费者不 ACK，消息留在 pending list 便于重试/人工处理
            throw new RuntimeException("面试评估失败: " + e.getMessage(), e);
        }
    }

    private String truncate(String value, int maxLength) {
        if (value == null || value.length() <= maxLength) {
            return value;
        }
        return value.substring(0, maxLength);
    }
}
