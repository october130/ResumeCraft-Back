package com.example.myself_resume_analyzer.ai.service;

import com.example.myself_resume_analyzer.ai.dto.AiProviderCreateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiProviderUpdateDTO;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;
import com.example.myself_resume_analyzer.ai.vo.AiConnectionTestVO;
import com.example.myself_resume_analyzer.ai.vo.AiProviderVO;

import java.util.List;

public interface AiProviderService {

    List<AiProviderVO> list();

    AiProviderVO create(AiProviderCreateDTO dto, Long operatorId);

    AiProviderVO update(Long id, AiProviderUpdateDTO dto, Long operatorId);

    void delete(Long id, Long operatorId);

    AiConnectionTestVO test(Long id, String modelName);

    AiProvider getEnabledProvider(Long id);
}
