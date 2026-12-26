package com.example.myself_resume_analyzer.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.ai.crypto.AiKeyCipher;
import com.example.myself_resume_analyzer.ai.dto.AiProviderCreateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiProviderUpdateDTO;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.mapper.AiModelMapper;
import com.example.myself_resume_analyzer.ai.mapper.AiProviderMapper;
import com.example.myself_resume_analyzer.ai.service.AiChatModelFactory;
import com.example.myself_resume_analyzer.ai.service.AiProviderService;
import com.example.myself_resume_analyzer.ai.vo.AiConnectionTestVO;
import com.example.myself_resume_analyzer.ai.vo.AiProviderVO;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.stereotype.Service;
import org.springframework.util.StringUtils;

import java.net.URI;
import java.time.LocalDateTime;
import java.util.List;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AiProviderServiceImpl implements AiProviderService {

    private static final String DEFAULT_PROTOCOL = "OPENAI_COMPATIBLE";

    @Resource
    private AiProviderMapper providerMapper;

    @Resource
    private AiModelMapper modelMapper;

    @Resource
    private AiKeyCipher keyCipher;

    @Resource
    private AiChatModelFactory chatModelFactory;

    @Override
    public List<AiProviderVO> list() {
        return providerMapper.selectList(new QueryWrapper<AiProvider>()
                        .orderByAsc("sort")
                        .orderByAsc("id"))
                .stream()
                .map(this::toVO)
                .collect(Collectors.toList());
    }

    @Override
    public AiProviderVO create(AiProviderCreateDTO dto, Long operatorId) {
        validateBaseUrl(dto.getBaseUrl());
        Long exists = providerMapper.selectCount(new QueryWrapper<AiProvider>()
                .eq("provider_code", dto.getProviderCode()));
        if (exists != null && exists > 0) {
            throw new BusinessException(ResultCode.AI_CONFIG_INVALID.getCode(), "providerCode 已存在");
        }

        AiProvider provider = new AiProvider();
        provider.setProviderCode(dto.getProviderCode());
        provider.setProviderName(dto.getProviderName());
        provider.setProtocol(DEFAULT_PROTOCOL);
        provider.setBaseUrl(dto.getBaseUrl().trim());
        provider.setEnabled(dto.getEnabled() == null ? 1 : dto.getEnabled());
        provider.setSort(dto.getSort() == null ? 0 : dto.getSort());
        provider.setRemark(dto.getRemark());
        if (StringUtils.hasText(dto.getApiKey())) {
            provider.setApiKeyEncrypted(keyCipher.encrypt(dto.getApiKey().trim()));
            provider.setApiKeyHint(last4(dto.getApiKey().trim()));
        }
        providerMapper.insert(provider);

        log.info("AI Provider 创建成功, operatorId={}, providerCode={}", operatorId, provider.getProviderCode());
        return toVO(providerMapper.selectById(provider.getId()));
    }

    @Override
    public AiProviderVO update(Long id, AiProviderUpdateDTO dto, Long operatorId) {
        AiProvider provider = requireProvider(id);
        validateBaseUrl(dto.getBaseUrl());

        provider.setProviderName(dto.getProviderName());
        provider.setBaseUrl(dto.getBaseUrl().trim());
        if (dto.getEnabled() != null) {
            provider.setEnabled(dto.getEnabled());
        }
        if (dto.getSort() != null) {
            provider.setSort(dto.getSort());
        }
        provider.setRemark(dto.getRemark());
        if (StringUtils.hasText(dto.getApiKey())) {
            String key = dto.getApiKey().trim();
            provider.setApiKeyEncrypted(keyCipher.encrypt(key));
            provider.setApiKeyHint(last4(key));
        }
        providerMapper.updateById(provider);
        chatModelFactory.evictProvider(id);

        log.info("AI Provider 更新成功, operatorId={}, providerId={}", operatorId, id);
        return toVO(providerMapper.selectById(id));
    }

    @Override
    public void delete(Long id, Long operatorId) {
        requireProvider(id);
        Long modelCount = modelMapper.selectCount(new QueryWrapper<AiModel>().eq("provider_id", id));
        if (modelCount != null && modelCount > 0) {
            throw new BusinessException(ResultCode.AI_CONFIG_INVALID.getCode(),
                    "该 Provider 下仍有模型，请先删除模型");
        }
        providerMapper.deleteById(id);
        chatModelFactory.evictProvider(id);
        log.info("AI Provider 删除成功, operatorId={}, providerId={}", operatorId, id);
    }

    @Override
    public AiConnectionTestVO test(Long id, String modelName) {
        AiProvider provider = requireProvider(id);
        AiModel model = resolveTestModel(id, modelName);

        AiConnectionTestVO result = new AiConnectionTestVO();
        result.setProviderId(id);
        result.setModelName(model.getModelName());
        result.setTestedAt(LocalDateTime.now());

        long start = System.currentTimeMillis();
        try {
            ChatModel chatModel = chatModelFactory.buildEphemeral(provider, model);
            String reply = ChatClient.create(chatModel)
                    .prompt()
                    .user("ping")
                    .call()
                    .content();
            boolean success = reply != null && !reply.isBlank();
            result.setSuccess(success);
            result.setMessage(success ? "连接成功" : "连接成功但返回为空");
        } catch (Exception e) {
            result.setSuccess(false);
            result.setMessage(sanitize(e.getMessage()));
            log.warn("AI 连通性测试失败, providerId={}, model={}, reason={}",
                    id, model.getModelName(), sanitize(e.getMessage()));
        }
        result.setLatencyMs(System.currentTimeMillis() - start);

        // 用 UpdateWrapper 显式 set，成功时才能把上一次的失败原因清空
        providerMapper.update(null, new UpdateWrapper<AiProvider>()
                .eq("id", id)
                .set("last_test_time", result.getTestedAt())
                .set("last_test_success", Boolean.TRUE.equals(result.getSuccess()) ? 1 : 0)
                .set("last_test_error", Boolean.TRUE.equals(result.getSuccess())
                        ? null
                        : truncate(result.getMessage(), 500)));
        return result;
    }

    @Override
    public AiProvider getEnabledProvider(Long id) {
        AiProvider provider = requireProvider(id);
        if (provider.getEnabled() == null || provider.getEnabled() != 1) {
            throw new BusinessException(ResultCode.AI_PROVIDER_DISABLED.getCode(),
                    "Provider " + provider.getProviderName() + " 已禁用");
        }
        return provider;
    }

    private AiProvider requireProvider(Long id) {
        AiProvider provider = providerMapper.selectById(id);
        if (provider == null) {
            throw new BusinessException(ResultCode.AI_PROVIDER_NOT_FOUND.getCode(), "AI Provider 不存在");
        }
        return provider;
    }

    private AiModel resolveTestModel(Long providerId, String modelName) {
        QueryWrapper<AiModel> wrapper = new QueryWrapper<AiModel>().eq("provider_id", providerId);
        if (StringUtils.hasText(modelName)) {
            wrapper.eq("model_name", modelName);
        } else {
            wrapper.eq("enabled", 1).orderByDesc("is_default").orderByAsc("sort").orderByAsc("id").last("LIMIT 1");
        }
        AiModel model = modelMapper.selectOne(wrapper);
        if (model == null) {
            throw new BusinessException(ResultCode.AI_MODEL_NOT_FOUND.getCode(),
                    "该 Provider 下没有可用模型，请先添加模型");
        }
        return model;
    }

    private void validateBaseUrl(String baseUrl) {
        try {
            URI uri = new URI(baseUrl.trim());
            String scheme = uri.getScheme();
            if (scheme == null || (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme))) {
                throw new IllegalArgumentException("仅支持 http/https");
            }
            if (uri.getHost() == null || uri.getHost().isBlank()) {
                throw new IllegalArgumentException("host 不能为空");
            }
            if (uri.getUserInfo() != null) {
                throw new IllegalArgumentException("baseUrl 不能包含用户信息");
            }
        } catch (Exception e) {
            throw new BusinessException(ResultCode.AI_CONFIG_INVALID.getCode(),
                    "baseUrl 不合法：" + e.getMessage());
        }
    }

    private AiProviderVO toVO(AiProvider provider) {
        AiProviderVO vo = new AiProviderVO();
        vo.setId(provider.getId());
        vo.setProviderCode(provider.getProviderCode());
        vo.setProviderName(provider.getProviderName());
        vo.setProtocol(provider.getProtocol());
        vo.setBaseUrl(provider.getBaseUrl());
        vo.setHasApiKey(StringUtils.hasText(provider.getApiKeyEncrypted()));
        vo.setApiKeyMasked(vo.getHasApiKey()
                ? "****" + (provider.getApiKeyHint() == null ? "" : provider.getApiKeyHint())
                : null);
        vo.setEnabled(provider.getEnabled());
        vo.setSort(provider.getSort());
        vo.setRemark(provider.getRemark());
        vo.setLastTestTime(provider.getLastTestTime());
        vo.setLastTestSuccess(provider.getLastTestSuccess());
        vo.setLastTestError(provider.getLastTestError());
        vo.setCreateTime(provider.getCreateTime());
        vo.setUpdateTime(provider.getUpdateTime());
        return vo;
    }

    private String last4(String key) {
        return key.length() <= 8 ? "" : key.substring(key.length() - 4);
    }

    private String sanitize(String message) {
        if (message == null || message.isBlank()) {
            return "未知错误";
        }
        String cleaned = message
                .replaceAll("(?i)bearer\\s+[A-Za-z0-9._\\-]+", "Bearer ****")
                .replaceAll("sk-[A-Za-z0-9._\\-]+", "sk-****");
        return truncate(cleaned, 300);
    }

    private String truncate(String text, int max) {
        if (text == null) {
            return null;
        }
        return text.length() <= max ? text : text.substring(0, max);
    }
}
