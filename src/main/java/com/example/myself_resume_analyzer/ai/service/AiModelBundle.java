package com.example.myself_resume_analyzer.ai.service;

import com.example.myself_resume_analyzer.ai.entity.AiModel;
import com.example.myself_resume_analyzer.ai.entity.AiProvider;

/**
 * 一次调用所需的 Provider + Model 组合。
 */
public record AiModelBundle(AiProvider provider, AiModel model) {
}
