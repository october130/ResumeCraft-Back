package com.example.myself_resume_analyzer.ai.tool;

/**
 * 单次对话的工具调用次数超出上限时抛出，用于真正中断模型的工具调用循环。
 */
public class ToolCallLimitExceededException extends RuntimeException {

    public ToolCallLimitExceededException(String message) {
        super(message);
    }
}
