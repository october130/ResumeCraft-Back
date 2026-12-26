package com.example.myself_resume_analyzer.ai.tool;

/**
 * 带调用预算的 ToolCallback 包装可实现此接口，供降级重试前重置预算，保证每个候选模型独立计数。
 */
public interface ResettableToolCallbackBudget {

    void resetBudget();
}
