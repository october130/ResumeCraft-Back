package com.example.myself_resume_analyzer.resume.controller;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.annotation.RequireRole;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/admin")
@Tag(name = "管理端")
public class AdminController {

    @GetMapping("/ping")
    @RequireRole("ADMIN")
    @Operation(summary = "管理员权限测试")
    public Result<String> ping() {
        return Result.success("pong");
    }
}
