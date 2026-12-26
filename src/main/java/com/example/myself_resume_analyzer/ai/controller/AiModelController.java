package com.example.myself_resume_analyzer.ai.controller;

import com.example.myself_resume_analyzer.ai.service.AiModelService;
import com.example.myself_resume_analyzer.ai.vo.AiPublicModelVO;
import com.example.myself_resume_analyzer.common.Result.Result;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/ai")
@Tag(name = "AI 模型")
public class AiModelController {

    @Resource
    private AiModelService aiModelService;

    @GetMapping("/models")
    @Operation(summary = "可用模型列表")
    public Result<List<AiPublicModelVO>> listModels() {
        return Result.success(aiModelService.listPublicModels());
    }
}
