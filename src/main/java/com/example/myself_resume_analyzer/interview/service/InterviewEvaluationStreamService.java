package com.example.myself_resume_analyzer.interview.service;

/**
 * 面试评估服务。
 * 由 Redis Stream 消费者调用，不再使用 @Async 线程池。
 */
public interface InterviewEvaluationStreamService {

    void evaluate(String sessionId);
}
