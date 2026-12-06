package com.example.myself_resume_analyzer.interview.state;

import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Map;
import java.util.Set;

/**
 * 面试评估状态机。
 *
 * <pre>
 * PENDING（待评估，新建会话默认值）
 *   → RUNNING（评估中）
 *
 * RUNNING（评估中）
 *   → COMPLETED（评估成功）
 *   → FAILED（评估失败，可重试）
 *
 * FAILED（评估失败）
 *   → RUNNING（重新评估）
 *
 * COMPLETED（终态，不可重复评估）
 * </pre>
 */
public enum EvaluationStatus {

    PENDING,
    RUNNING,
    COMPLETED,
    FAILED;

    private static final Map<EvaluationStatus, Set<EvaluationStatus>> ALLOWED =
            new EnumMap<>(EvaluationStatus.class);

    static {
        ALLOWED.put(PENDING, EnumSet.of(RUNNING));
        ALLOWED.put(RUNNING, EnumSet.of(COMPLETED, FAILED));
        ALLOWED.put(FAILED, EnumSet.of(RUNNING));
        ALLOWED.put(COMPLETED, EnumSet.noneOf(EvaluationStatus.class));
    }

    /**
     * 兼容历史数据：评估状态为空时按 PENDING 处理。
     */
    public static EvaluationStatus of(String value) {
        if (value == null || value.isBlank()) {
            return PENDING;
        }
        try {
            return valueOf(value);
        } catch (IllegalArgumentException e) {
            throw new IllegalStateException("未知的评估状态：" + value);
        }
    }

    public boolean canTransitionTo(EvaluationStatus target) {
        return ALLOWED.getOrDefault(this, Set.of()).contains(target);
    }

    /**
     * 是否可以发起（或重新发起）评估。
     */
    public boolean canStart() {
        return this == PENDING || this == FAILED;
    }
}
