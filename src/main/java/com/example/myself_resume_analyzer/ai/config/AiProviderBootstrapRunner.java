package com.example.myself_resume_analyzer.ai.config;

import com.example.myself_resume_analyzer.ai.service.AiBootstrapService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.stereotype.Component;

/**
 * 首次启动且 ai_provider 为空时，把旧的 spring.ai.dashscope 配置引导成一条 Provider/Model。
 * 失败只告警，不阻断应用启动。
 */
@Slf4j
@Component
public class AiProviderBootstrapRunner implements ApplicationRunner {

    @Value("${spring.ai.dashscope.api-key:}")
    private String legacyApiKey;

    @Value("${spring.ai.dashscope.chat.options.model:qwen-plus}")
    private String legacyModel;

    @Value("${spring.ai.dashscope.chat.options.temperature:0.7}")
    private Double legacyTemperature;

    @Resource
    private AiBootstrapService bootstrapService;

    @Override
    public void run(ApplicationArguments args) {
        if (legacyApiKey == null || legacyApiKey.isBlank() || legacyApiKey.startsWith("your-")) {
            log.warn("未检测到有效的 DASHSCOPE_API_KEY，跳过 AI Provider 引导；"
                    + "请管理员通过 /api/admin/ai 配置模型");
            return;
        }
        try {
            bootstrapService.bootstrapFromLegacyDashScope(legacyApiKey, legacyModel, legacyTemperature);
        } catch (DuplicateKeyException e) {
            log.info("AI Provider 已被其他实例引导，跳过");
        } catch (Exception e) {
            log.warn("AI Provider 引导失败（不影响启动）: {}", e.getMessage());
        }
    }
}
