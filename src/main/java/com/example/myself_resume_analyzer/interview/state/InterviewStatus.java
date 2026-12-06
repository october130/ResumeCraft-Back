package com.example.myself_resume_analyzer.interview.state;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 面试会话状态机。
 *
 * <pre>
 * CREATED（已创建，尚未答题）
 *   → IN_PROGRESS（继续答题）
 *   → COMPLETED（只有一道题时，答完直接完成）
 *
 * IN_PROGRESS（答题中）
 *   → IN_PROGRESS（继续答下一题）
 *   → COMPLETED（最后一题答完）
 *
 * COMPLETED（已答完，等待评估）
 *   → EVALUATED（评估完成）
 *
 * EVALUATED（终态，不可再答题、不可再评估）
 * </pre>
 */
public enum InterviewStatus {

    CREATED,
    IN_PROGRESS,
    COMPLETED,
    EVALUATED;

    private static final Map<InterviewStatus, Set<InterviewStatus>> ALLOWED =
            new EnumMap<>(InterviewStatus.class);

    static {
        ALLOWED.put(CREATED, EnumSet.of(IN_PROGRESS, COMPLETED));
        ALLOWED.put(IN_PROGRESS, EnumSet.of(IN_PROGRESS, COMPLETED));
        ALLOWED.put(COMPLETED, EnumSet.of(EVALUATED));
        ALLOWED.put(EVALUATED, EnumSet.noneOf(InterviewStatus.class));
    }

    /**
     * 兼容历史数据：状态为空时按 CREATED 处理，未知值直接报错，避免脏数据被静默放过。
     */
    public static InterviewStatus of(String value) {
        if (value == null || value.isBlank()) {
            return CREATED;
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("未知的面试状态：" + value);
        }
    }

    public boolean canTransitionTo(InterviewStatus target) {
        return ALLOWED.getOrDefault(this, Set.of()).contains(target);
    }

    /**
     * 是否还能继续提交答案。
     */
    public boolean canAnswer() {
        return this == CREATED || this == IN_PROGRESS;
    }
}
