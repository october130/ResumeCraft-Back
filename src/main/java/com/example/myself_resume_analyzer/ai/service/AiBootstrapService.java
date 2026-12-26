package com.example.myself_resume_analyzer.ai.service;

/**
 * 首次启动时从旧 DashScope 配置引导 Provider/Model。
 */
public interface AiBootstrapService {

    void bootstrapFromLegacyDashScope(String apiKey, String modelName, Double temperature);
}
