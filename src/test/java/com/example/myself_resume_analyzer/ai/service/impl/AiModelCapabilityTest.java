package com.example.myself_resume_analyzer.ai.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.example.myself_resume_analyzer.ai.config.AiProperties;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.mapper.AiModelMapper;
import com.example.myself_resume_analyzer.ai.mapper.AiProviderMapper;
import com.example.myself_resume_analyzer.ai.service.AiChatModelFactory;
import com.example.myself_resume_analyzer.ai.service.AiModelBundle;
import com.example.myself_resume_analyzer.ai.service.AiProviderService;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class AiModelCapabilityTest {

    private AiModelServiceImpl service;
    private AiModelMapper modelMapper;
    private AiProviderMapper providerMapper;
    private AiProviderService providerService;

    @BeforeEach
    void setUp() {
        service = new AiModelServiceImpl();
        modelMapper = mock(AiModelMapper.class);
        providerMapper = mock(AiProviderMapper.class);
        providerService = mock(AiProviderService.class);
        ReflectionTestUtils.setField(service, "modelMapper", modelMapper);
        ReflectionTestUtils.setField(service, "providerMapper", providerMapper);
        ReflectionTestUtils.setField(service, "providerService", providerService);
        ReflectionTestUtils.setField(service, "chatModelFactory", mock(AiChatModelFactory.class));
        AiProperties properties = new AiProperties();
        properties.getChat().setFallbackMax(1);
        ReflectionTestUtils.setField(service, "aiProperties", properties);
    }

    @Test
    void explicitModelRejectsMissingToolOrStreamCapability() {
        AiProvider provider = provider(1L);
        AiModel noTool = model(11L, 1L, 0, 1);
        when(modelMapper.selectById(11L)).thenReturn(noTool);

        BusinessException ex1 = assertThrows(BusinessException.class,
                () -> service.resolveChatCandidates(11L, true, false));
        assertEquals(ResultCode.AI_CONFIG_INVALID.getCode(), ex1.getCode());

        AiModel noStream = model(12L, 1L, 1, 0);
        when(modelMapper.selectById(12L)).thenReturn(noStream);
        BusinessException ex2 = assertThrows(BusinessException.class,
                () -> service.resolveChatCandidates(12L, true, true));
        assertEquals(ResultCode.AI_CONFIG_INVALID.getCode(), ex2.getCode());

        AiModel ok = model(13L, 1L, 1, 1);
        when(modelMapper.selectById(13L)).thenReturn(ok);
        when(providerService.getEnabledProvider(1L)).thenReturn(provider);
        List<AiModelBundle> result = service.resolveChatCandidates(13L, true, true);
        assertEquals(1, result.size());
        assertEquals(13L, result.get(0).model().getId());
    }

    @Test
    @SuppressWarnings("unchecked")
    void defaultModelQueryFiltersByRequestedCapabilities() {
        AiProvider provider = provider(1L);
        AiModel defaultModel = model(21L, 1L, 1, 1);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(provider));
        when(modelMapper.selectOne(any(Wrapper.class))).thenReturn(defaultModel);
        when(providerMapper.selectById(1L)).thenReturn(provider);

        List<AiModelBundle> toolsStream = service.resolveChatCandidates(null, true, true);

        assertEquals(1, toolsStream.size());
        ArgumentCaptor<Wrapper<AiModel>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(modelMapper).selectOne(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertTrue(sql.contains("supports_tool"), "sql must filter supports_tool: " + sql);
        assertTrue(sql.contains("supports_stream"), "sql must filter supports_stream: " + sql);
        assertTrue(((com.baomidou.mybatisplus.core.conditions.AbstractWrapper<?, ?, ?>) captor.getValue()).getParamNameValuePairs().values().contains(1));
    }

    @Test
    @SuppressWarnings("unchecked")
    void plainChatDoesNotRequireToolOrStreamCapabilities() {
        AiProvider provider = provider(1L);
        AiModel defaultModel = model(22L, 1L, 0, 0);
        when(providerMapper.selectList(any(Wrapper.class))).thenReturn(List.of(provider));
        when(modelMapper.selectOne(any(Wrapper.class))).thenReturn(defaultModel);
        when(providerMapper.selectById(1L)).thenReturn(provider);

        service.resolveChatCandidates(null);

        ArgumentCaptor<Wrapper<AiModel>> captor = ArgumentCaptor.forClass(Wrapper.class);
        verify(modelMapper).selectOne(captor.capture());
        String sql = captor.getValue().getSqlSegment();
        assertFalse(sql.contains("supports_tool"), "plain chat should not filter supports_tool: " + sql);
        assertFalse(sql.contains("supports_stream"), "plain chat should not filter supports_stream: " + sql);
    }

    private static AiProvider provider(Long id) {
        AiProvider p = new AiProvider();
        p.setId(id);
        p.setProviderCode("p" + id);
        p.setProviderName("p" + id);
        p.setEnabled(1);
        return p;
    }

    private static AiModel model(Long id, Long providerId, int supportsTool, int supportsStream) {
        AiModel m = new AiModel();
        m.setId(id);
        m.setProviderId(providerId);
        m.setModelName("m" + id);
        m.setSupportsTool(supportsTool);
        m.setSupportsStream(supportsStream);
        m.setEnabled(1);
        m.setIsDefault(1);
        return m;
    }
}
