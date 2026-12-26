package com.example.myself_resume_analyzer.ai.service.impl;

import com.example.myself_resume_analyzer.ai.crypto.AiKeyCipher;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.mapper.AiModelMapper;
import com.example.myself_resume_analyzer.ai.mapper.AiProviderMapper;
import com.example.myself_resume_analyzer.ai.service.AiBootstrapService;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;

@Slf4j
@Service
public class AiBootstrapServiceImpl implements AiBootstrapService {

    private static final String DASHSCOPE_CODE = "dashscope";
    private static final String DASHSCOPE_BASE_URL = "https://dashscope.aliyuncs.com/compatible-mode/v1";

    @Resource
    private AiProviderMapper providerMapper;

    @Resource
    private AiModelMapper modelMapper;

    @Resource
    private AiKeyCipher keyCipher;

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void bootstrapFromLegacyDashScope(String apiKey, String modelName, Double temperature) {
        Long count = providerMapper.selectCount(null);
        if (count != null && count > 0) {
            return;
        }

        AiProvider provider = new AiProvider();
        provider.setProviderCode(DASHSCOPE_CODE);
        provider.setProviderName("通义千问(DashScope)");
        provider.setProtocol("OPENAI_COMPATIBLE");
        provider.setBaseUrl(DASHSCOPE_BASE_URL);
        provider.setApiKeyEncrypted(keyCipher.encrypt(apiKey));
        provider.setApiKeyHint(apiKey.length() <= 8 ? "" : apiKey.substring(apiKey.length() - 4));
        provider.setEnabled(1);
        provider.setSort(0);
        provider.setRemark("启动时从 spring.ai.dashscope 配置引导");
        providerMapper.insert(provider);

        AiModel model = new AiModel();
        model.setProviderId(provider.getId());
        model.setModelName(modelName);
        model.setDisplayName(modelName);
        model.setTemperature(BigDecimal.valueOf(temperature == null ? 0.7d : temperature));
        model.setMaxTokens(2048);
        model.setSupportsStream(1);
        model.setSupportsTool(1);
        model.setSupportsVision(0);
        model.setEnabled(1);
        model.setIsDefault(1);
        model.setSort(0);
        model.setRemark("默认模型");
        modelMapper.insert(model);

        log.info("已从旧 DashScope 配置引导 AI Provider/Model, model={}", modelName);
    }
}
