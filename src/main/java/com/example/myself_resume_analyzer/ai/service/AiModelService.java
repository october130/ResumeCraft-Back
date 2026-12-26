package com.example.myself_resume_analyzer.ai.service;

import com.example.myself_resume_analyzer.ai.dto.AiModelCreateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiModelUpdateDTO;
import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.vo.AiConnectionTestVO;
import com.example.myself_resume_analyzer.ai.vo.AiModelVO;
import com.example.myself_resume_analyzer.ai.vo.AiPublicModelVO;

import java.util.List;

public interface AiModelService {

    List<AiModelVO> list(Long providerId);

    AiModelVO create(AiModelCreateDTO dto, Long operatorId);

    AiModelVO update(Long id, AiModelUpdateDTO dto, Long operatorId);

    void delete(Long id, Long operatorId);

    void setDefault(Long id, Long operatorId);

    AiConnectionTestVO test(Long id);

    List<AiPublicModelVO> listPublicModels();

    /**
     * 解析本次调用可用的模型：主模型 + 最多 N 个不同 Provider 的降级模型。
     * modelId 非空时只返回该模型，不降级。
     */
    List<AiModelBundle> resolveChatCandidates(Long modelId);

    List<AiModelBundle> resolveChatCandidates(Long modelId, boolean tools, boolean stream);

    AiModel getEnabledModel(Long id);
}
