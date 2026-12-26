package com.example.myself_resume_analyzer.ai.controller;

import com.example.myself_resume_analyzer.ai.dto.AiConnectionTestDTO;
import com.example.myself_resume_analyzer.ai.dto.AiModelCreateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiModelUpdateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiProviderCreateDTO;
import com.example.myself_resume_analyzer.ai.dto.AiProviderUpdateDTO;
import com.example.myself_resume_analyzer.ai.service.AiModelService;
import com.example.myself_resume_analyzer.ai.service.AiProviderService;
import com.example.myself_resume_analyzer.ai.vo.AiConnectionTestVO;
import com.example.myself_resume_analyzer.ai.vo.AiModelVO;
import com.example.myself_resume_analyzer.ai.vo.AiProviderVO;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.annotation.RequireRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api/admin/ai")
@RequireRole("ADMIN")
@Tag(name = "管理端-AI 模型配置")
public class AiAdminController {

    @Resource
    private AiProviderService aiProviderService;

    @Resource
    private AiModelService aiModelService;

    @GetMapping("/providers")
    @Operation(summary = "Provider 列表")
    public Result<List<AiProviderVO>> listProviders() {
        return Result.success(aiProviderService.list());
    }

    @PostMapping("/providers")
    @Operation(summary = "新增 Provider")
    public Result<AiProviderVO> createProvider(@Valid @RequestBody AiProviderCreateDTO dto,
                                               HttpServletRequest request) {
        return Result.success(aiProviderService.create(dto, currentUserId(request)));
    }

    @PutMapping("/providers/{id}")
    @Operation(summary = "更新 Provider")
    public Result<AiProviderVO> updateProvider(@PathVariable Long id,
                                               @Valid @RequestBody AiProviderUpdateDTO dto,
                                               HttpServletRequest request) {
        return Result.success(aiProviderService.update(id, dto, currentUserId(request)));
    }

    @DeleteMapping("/providers/{id}")
    @Operation(summary = "删除 Provider")
    public Result<Void> deleteProvider(@PathVariable Long id, HttpServletRequest request) {
        aiProviderService.delete(id, currentUserId(request));
        return Result.success();
    }

    @PostMapping("/providers/{id}/test")
    @Operation(summary = "Provider 连通性测试")
    public Result<AiConnectionTestVO> testProvider(@PathVariable Long id,
                                                   @RequestBody(required = false) AiConnectionTestDTO dto) {
        String modelName = dto == null ? null : dto.getModelName();
        return Result.success(aiProviderService.test(id, modelName));
    }

    @GetMapping("/models")
    @Operation(summary = "模型列表")
    public Result<List<AiModelVO>> listModels(@RequestParam(required = false) Long providerId) {
        return Result.success(aiModelService.list(providerId));
    }

    @PostMapping("/models")
    @Operation(summary = "新增模型")
    public Result<AiModelVO> createModel(@Valid @RequestBody AiModelCreateDTO dto,
                                         HttpServletRequest request) {
        return Result.success(aiModelService.create(dto, currentUserId(request)));
    }

    @PutMapping("/models/{id}")
    @Operation(summary = "更新模型")
    public Result<AiModelVO> updateModel(@PathVariable Long id,
                                         @Valid @RequestBody AiModelUpdateDTO dto,
                                         HttpServletRequest request) {
        return Result.success(aiModelService.update(id, dto, currentUserId(request)));
    }

    @DeleteMapping("/models/{id}")
    @Operation(summary = "删除模型")
    public Result<Void> deleteModel(@PathVariable Long id, HttpServletRequest request) {
        aiModelService.delete(id, currentUserId(request));
        return Result.success();
    }

    @PostMapping("/models/{id}/default")
    @Operation(summary = "设为全局默认模型")
    public Result<Void> setDefault(@PathVariable Long id, HttpServletRequest request) {
        aiModelService.setDefault(id, currentUserId(request));
        return Result.success();
    }

    @PostMapping("/models/{id}/test")
    @Operation(summary = "单模型连通性测试")
    public Result<AiConnectionTestVO> testModel(@PathVariable Long id) {
        return Result.success(aiModelService.test(id));
    }

    private Long currentUserId(HttpServletRequest request) {
        return (Long) request.getAttribute("userId");
    }
}
