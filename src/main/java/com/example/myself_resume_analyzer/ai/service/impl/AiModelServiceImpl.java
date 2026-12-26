package com.example.myself_resume_analyzer.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.ai.config.AiProperties;
import com.example.myself_resume_analyzer.ai.dto.AiModelCreateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiModelUpdateDTO;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.mapper.AiModelMapper;
import com.example.myself_resume_analyzer.ai.mapper.AiProviderMapper;
import com.example.myself_resume_analyzer.ai.service.AiChatModelFactory;
import com.example.myself_resume_analyzer.ai.service.AiModelBundle;
import com.example.myself_resume_analyzer.ai.service.AiModelService;
import com.example.myself_resume_analyzer.ai.service.AiProviderService;
import com.example.myself_resume_analyzer.ai.vo.AiConnectionTestVO;
import com.example.myself_resume_analyzer.ai.vo.AiModelVO;
import com.example.myself_resume_analyzer.ai.vo.AiPublicModelVO;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Slf4j
@Service
public class AiModelServiceImpl implements AiModelService {

    @Resource
    private AiModelMapper modelMapper;

    @Resource
    private AiProviderMapper providerMapper;

    @Resource
    private AiProviderService providerService;

    @Resource
    private AiChatModelFactory chatModelFactory;

    @Resource
    private AiProperties aiProperties;

    @Override
    public List<AiModelVO> list(Long providerId) {
        QueryWrapper<AiModel> wrapper = new QueryWrapper<AiModel>()
                .orderByAsc("sort")
                .orderByAsc("id");
        if (providerId != null) {
            wrapper.eq("provider_id", providerId);
        }
        List<AiModel> models = modelMapper.selectList(wrapper);
        Map<Long, String> providerNames = providerNames();
        return models.stream().map(m -> toVO(m, providerNames)).collect(Collectors.toList());
    }

    @Override
    public AiModelVO create(AiModelCreateDTO dto, Long operatorId) {
        AiProvider provider = requireProvider(dto.getProviderId());
        Long exists = modelMapper.selectCount(new QueryWrapper<AiModel>()
                .eq("provider_id", dto.getProviderId())
                .eq("model_name", dto.getModelName()));
        if (exists != null && exists > 0) {
            throw new BusinessException(ResultCode.AI_CONFIG_INVALID.getCode(), "该 Provider 下模型已存在");
        }

        AiModel model = new AiModel();
        model.setProviderId(dto.getProviderId());
        model.setModelName(dto.getModelName().trim());
        model.setDisplayName(dto.getDisplayName());
        model.setTemperature(dto.getTemperature() == null ? new BigDecimal("0.70") : dto.getTemperature());
        model.setMaxTokens(dto.getMaxTokens() == null ? 2048 : dto.getMaxTokens());
        model.setTopP(dto.getTopP());
        model.setSupportsStream(dto.getSupportsStream() == null ? 1 : dto.getSupportsStream());
        model.setSupportsTool(dto.getSupportsTool() == null ? 0 : dto.getSupportsTool());
        model.setSupportsVision(dto.getSupportsVision() == null ? 0 : dto.getSupportsVision());
        model.setEnabled(dto.getEnabled() == null ? 1 : dto.getEnabled());
        model.setIsDefault(0);
        model.setSort(dto.getSort() == null ? 0 : dto.getSort());
        model.setRemark(dto.getRemark());
        modelMapper.insert(model);
        chatModelFactory.evictProvider(provider.getId());

        log.info("AI Model 创建成功, operatorId={}, providerId={}, model={}",
                operatorId, provider.getId(), model.getModelName());
        return toVO(modelMapper.selectById(model.getId()), providerNames());
    }

    @Override
    public AiModelVO update(Long id, AiModelUpdateDTO dto, Long operatorId) {
        AiModel model = requireModel(id);
        model.setModelName(dto.getModelName().trim());
        model.setDisplayName(dto.getDisplayName());
        if (dto.getTemperature() != null) {
            model.setTemperature(dto.getTemperature());
        }
        if (dto.getMaxTokens() != null) {
            model.setMaxTokens(dto.getMaxTokens());
        }
        if (dto.getTopP() != null) {
            model.setTopP(dto.getTopP());
        }
        if (dto.getSupportsStream() != null) {
            model.setSupportsStream(dto.getSupportsStream());
        }
        if (dto.getSupportsTool() != null) {
            model.setSupportsTool(dto.getSupportsTool());
        }
        if (dto.getSupportsVision() != null) {
            model.setSupportsVision(dto.getSupportsVision());
        }
        if (dto.getEnabled() != null) {
            model.setEnabled(dto.getEnabled());
        }
        if (dto.getSort() != null) {
            model.setSort(dto.getSort());
        }
        model.setRemark(dto.getRemark());
        if (model.getEnabled() != null && model.getEnabled() == 0) {
            model.setIsDefault(0);
        }
        modelMapper.updateById(model);
        chatModelFactory.evictModel(id);
        chatModelFactory.evictProvider(model.getProviderId());

        log.info("AI Model 更新成功, operatorId={}, modelId={}", operatorId, id);
        return toVO(modelMapper.selectById(id), providerNames());
    }

    @Override
    public void delete(Long id, Long operatorId) {
        AiModel model = requireModel(id);
        modelMapper.deleteById(id);
        chatModelFactory.evictModel(id);
        chatModelFactory.evictProvider(model.getProviderId());
        log.info("AI Model 删除成功, operatorId={}, modelId={}", operatorId, id);
    }

    @Override
    @Transactional(rollbackFor = Exception.class)
    public void setDefault(Long id, Long operatorId) {
        AiModel model = getEnabledModel(id);
        providerService.getEnabledProvider(model.getProviderId());

        modelMapper.update(null, new UpdateWrapper<AiModel>().set("is_default", 0));
        modelMapper.update(null, new UpdateWrapper<AiModel>()
                .eq("id", id)
                .set("is_default", 1));
        chatModelFactory.evictAll();
        log.info("AI 默认模型设置成功, operatorId={}, modelId={}", operatorId, id);
    }

    @Override
    public AiConnectionTestVO test(Long id) {
        AiModel model = requireModel(id);
        return providerService.test(model.getProviderId(), model.getModelName());
    }

    @Override
    public List<AiPublicModelVO> listPublicModels() {
        List<AiProvider> providers = providerMapper.selectList(new QueryWrapper<AiProvider>()
                .eq("enabled", 1)
                .orderByAsc("sort")
                .orderByAsc("id"));
        if (providers.isEmpty()) {
            return new ArrayList<>();
        }
        Map<Long, AiProvider> providerMap = providers.stream()
                .collect(Collectors.toMap(AiProvider::getId, p -> p));

        List<AiModel> models = modelMapper.selectList(new QueryWrapper<AiModel>()
                .eq("enabled", 1)
                .in("provider_id", providerMap.keySet())
                .orderByDesc("is_default")
                .orderByAsc("sort")
                .orderByAsc("id"));

        return models.stream().map(m -> {
            AiProvider provider = providerMap.get(m.getProviderId());
            AiPublicModelVO vo = new AiPublicModelVO();
            vo.setId(m.getId());
            vo.setProviderName(provider == null ? null : provider.getProviderName());
            vo.setModelName(m.getModelName());
            vo.setDisplayName(m.getDisplayName());
            vo.setIsDefault(m.getIsDefault());
            vo.setSupportsStream(m.getSupportsStream());
            vo.setSupportsTool(m.getSupportsTool());
            vo.setSupportsVision(m.getSupportsVision());
            return vo;
        }).collect(Collectors.toList());
    }

    @Override
    public List<AiModelBundle> resolveChatCandidates(Long modelId) {
        return resolveChatCandidates(modelId, false, false);
    }

    @Override
    public List<AiModelBundle> resolveChatCandidates(Long modelId, boolean tools, boolean stream) {
        if (modelId != null) {
            AiModel model = getEnabledModel(modelId);
            if ((tools && !Integer.valueOf(1).equals(model.getSupportsTool()))
                    || (stream && !Integer.valueOf(1).equals(model.getSupportsStream()))) {
                throw new BusinessException(ResultCode.AI_CONFIG_INVALID.getCode(), "模型不支持请求的能力");
            }
            AiProvider provider = providerService.getEnabledProvider(model.getProviderId());
            return List.of(new AiModelBundle(provider, model));
        }

        List<AiProvider> providers = providerMapper.selectList(new QueryWrapper<AiProvider>()
                .eq("enabled", 1)
                .orderByAsc("sort")
                .orderByAsc("id"));
        if (providers.isEmpty()) {
            throw new BusinessException(ResultCode.AI_NO_AVAILABLE_MODEL.getCode(), "暂无可用 AI 模型，请联系管理员");
        }
        // 存在已配置 API Key 的 Provider 时，优先从中选择主模型与降级模型；
        // 避免默认模型所属 Provider 缺少 Key 时阻断简历评估等调用，可自动回退到已配置 Key 的模型（如 DeepSeek）。
        List<AiProvider> keyedProviders = providers.stream()
                .filter(this::hasConfiguredApiKey)
                .toList();
        if (!keyedProviders.isEmpty()) {
            providers = keyedProviders;
        }

        List<AiModelBundle> candidates = new ArrayList<>();
        AiModel primary = findDefaultModel(providers, tools, stream);
        if (primary == null) {
            primary = findFirstModel(providers, tools, stream);
        }
        if (primary == null) {
            throw new BusinessException(ResultCode.AI_NO_AVAILABLE_MODEL.getCode(), "暂无可用 AI 模型，请联系管理员");
        }
        AiProvider primaryProvider = requireProvider(primary.getProviderId());
        candidates.add(new AiModelBundle(primaryProvider, primary));

        int fallbackNeeded = Math.max(0, aiProperties.getChat().getFallbackMax());
        for (AiProvider provider : providers) {
            if (fallbackNeeded <= 0) {
                break;
            }
            if (provider.getId().equals(primary.getProviderId())) {
                continue;
            }
            AiModel fallback = findFirstModelOfProvider(provider.getId(), tools, stream);
            if (fallback != null) {
                candidates.add(new AiModelBundle(provider, fallback));
                fallbackNeeded--;
            }
        }
        return candidates;
    }

    @Override
    public AiModel getEnabledModel(Long id) {
        AiModel model = requireModel(id);
        if (model.getEnabled() == null || model.getEnabled() != 1) {
            throw new BusinessException(ResultCode.AI_MODEL_DISABLED.getCode(), "AI 模型已禁用");
        }
        return model;
    }

    private AiModel findDefaultModel(List<AiProvider> enabledProviders, boolean tools, boolean stream) {
        List<Long> providerIds = enabledProviders.stream().map(AiProvider::getId).toList();
        AiModel model = modelMapper.selectOne(new QueryWrapper<AiModel>()
                .eq(tools, "supports_tool", 1).eq(stream, "supports_stream", 1)
                .eq("is_default", 1)
                .eq("enabled", 1)
                .in("provider_id", providerIds)
                .last("LIMIT 1"));
        return model;
    }

    private AiModel findFirstModel(List<AiProvider> providers, boolean tools, boolean stream) {
        for (AiProvider provider : providers) {
            AiModel model = findFirstModelOfProvider(provider.getId(), tools, stream);
            if (model != null) {
                return model;
            }
        }
        return null;
    }

    private AiModel findFirstModelOfProvider(Long providerId, boolean tools, boolean stream) {
        return modelMapper.selectOne(new QueryWrapper<AiModel>()
                .eq(tools, "supports_tool", 1).eq(stream, "supports_stream", 1)
                .eq("provider_id", providerId)
                .eq("enabled", 1)
                .orderByDesc("is_default")
                .orderByAsc("sort")
                .orderByAsc("id")
                .last("LIMIT 1"));
    }

    private boolean hasConfiguredApiKey(AiProvider provider) {
        if ("ollama".equalsIgnoreCase(provider.getProviderCode())) {
            return true;
        }
        return provider.getApiKeyEncrypted() != null && !provider.getApiKeyEncrypted().isBlank();
    }

    private AiProvider requireProvider(Long id) {
        AiProvider provider = providerMapper.selectById(id);
        if (provider == null) {
            throw new BusinessException(ResultCode.AI_PROVIDER_NOT_FOUND.getCode(), "AI Provider 不存在");
        }
        return provider;
    }

    private AiModel requireModel(Long id) {
        AiModel model = modelMapper.selectById(id);
        if (model == null) {
            throw new BusinessException(ResultCode.AI_MODEL_NOT_FOUND.getCode(), "AI 模型不存在");
        }
        return model;
    }

    private Map<Long, String> providerNames() {
        Map<Long, String> map = new HashMap<>();
        for (AiProvider provider : providerMapper.selectList(null)) {
            map.put(provider.getId(), provider.getProviderName());
        }
        return map;
    }

    private AiModelVO toVO(AiModel model, Map<Long, String> providerNames) {
        AiModelVO vo = new AiModelVO();
        vo.setId(model.getId());
        vo.setProviderId(model.getProviderId());
        vo.setProviderName(providerNames.get(model.getProviderId()));
        vo.setModelName(model.getModelName());
        vo.setDisplayName(model.getDisplayName());
        vo.setTemperature(model.getTemperature());
        vo.setMaxTokens(model.getMaxTokens());
        vo.setTopP(model.getTopP());
        vo.setSupportsStream(model.getSupportsStream());
        vo.setSupportsTool(model.getSupportsTool());
        vo.setSupportsVision(model.getSupportsVision());
        vo.setEnabled(model.getEnabled());
        vo.setIsDefault(model.getIsDefault());
        vo.setSort(model.getSort());
        vo.setRemark(model.getRemark());
        vo.setCreateTime(model.getCreateTime());
        vo.setUpdateTime(model.getUpdateTime());
        return vo;
    }
}
