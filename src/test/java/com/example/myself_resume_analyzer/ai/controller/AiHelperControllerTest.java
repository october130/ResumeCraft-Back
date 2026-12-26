package com.example.myself_resume_analyzer.ai.controller;

import com.example.myself_resume_analyzer.ai.helper.AiHelper;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import com.example.myself_resume_analyzer.common.exception.GlobalExceptionHandler;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.Map;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AiHelperControllerTest {

    private final ObjectMapper objectMapper = new ObjectMapper();
    private AiHelper aiHelper;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        aiHelper = mock(AiHelper.class);
        AiHelperController controller = new AiHelperController();
        ReflectionTestUtils.setField(controller, "aiHelper", aiHelper);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
    }

    @Test
    void chatReturnsAnswerWrappedInResult() throws Exception {
        when(aiHelper.answer("怎么讲项目经历？")).thenReturn("用 STAR 法则组织回答。");

        mockMvc.perform(post("/api/ai-helper/chat")
                        .requestAttr("userId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "怎么讲项目经历？"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.SUCCESS.getCode()))
                .andExpect(jsonPath("$.data.answer").value("用 STAR 法则组织回答。"));
    }

    @Test
    void chatRejectsBlankMessage() throws Exception {
        mockMvc.perform(post("/api/ai-helper/chat")
                        .requestAttr("userId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", ""))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.PARAM_ERROR.getCode()));
    }

    @Test
    void chatReturnsUnauthorizedWhenUserMissing() throws Exception {
        mockMvc.perform(post("/api/ai-helper/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "面试技巧"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.UNAUTHORIZED.getCode()));
    }

    @Test
    void chatReturnsAiErrorCodeFromHelper() throws Exception {
        when(aiHelper.answer("面试技巧"))
                .thenThrow(new BusinessException(ResultCode.AI_NO_AVAILABLE_MODEL.getCode(),
                        ResultCode.AI_NO_AVAILABLE_MODEL.getMessage()));

        mockMvc.perform(post("/api/ai-helper/chat")
                        .requestAttr("userId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(Map.of("message", "面试技巧"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(ResultCode.AI_NO_AVAILABLE_MODEL.getCode()))
                .andExpect(jsonPath("$.message").value(ResultCode.AI_NO_AVAILABLE_MODEL.getMessage()));
    }
}
