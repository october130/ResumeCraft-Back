package com.example.myself_resume_analyzer.interview.state;

import com.example.myself_resume_analyzer.interview.entity.Session;
import org.springframework.stereotype.Component;

/**
 * 面试会话状态机入口：集中收口状态流转规则，业务代码不再直接写字符串状态。
 */
@Component
public class SessionStateMachine {

    public InterviewStatus currentStatus(Session session) {
        return InterviewStatus.of(session.getStatus());
    }

    public EvaluationStatus currentEvaluationStatus(Session session) {
        return EvaluationStatus.of(session.getEvaluateStatus());
    }

    /**
     * 提交答案前校验：只有 CREATED / IN_PROGRESS 可以答题。
     */
    public void assertCanAnswer(Session session) {
        InterviewStatus current = currentStatus(session);
        if (!current.canAnswer()) {
            throw new IllegalStateException("当前面试状态为 " + current + "，不能再提交答案");
        }
    }

    /**
     * 计算答完当前题后的目标状态，并校验流转是否合法。
     *
     * @param lastQuestion 是否最后一题
     */
    public InterviewStatus nextStatusAfterAnswer(Session session, boolean lastQuestion) {
        InterviewStatus current = currentStatus(session);
        InterviewStatus target = lastQuestion ? InterviewStatus.COMPLETED : InterviewStatus.IN_PROGRESS;
        if (!current.canTransitionTo(target)) {
            throw new IllegalStateException("面试状态不允许从 " + current + " 变更为 " + target);
        }
        return target;
    }

    /**
     * 发起评估前校验：面试必须已答完，且评估处于 PENDING / FAILED（可重试）。
     */
    public void assertCanEvaluate(Session session) {
        InterviewStatus interview = currentStatus(session);
        if (interview != InterviewStatus.COMPLETED) {
            throw new IllegalStateException("只有 COMPLETED 状态的面试才能评估，当前为 " + interview);
        }
        EvaluationStatus evaluation = currentEvaluationStatus(session);
        if (!evaluation.canStart()) {
            throw new IllegalStateException("当前评估状态为 " + evaluation + "，不能重复发起评估");
        }
    }

    public EvaluationStatus nextEvaluationStatus(Session session, EvaluationStatus target) {
        EvaluationStatus current = currentEvaluationStatus(session);
        if (!current.canTransitionTo(target)) {
            throw new IllegalStateException("评估状态不允许从 " + current + " 变更为 " + target);
        }
        return target;
    }
}
