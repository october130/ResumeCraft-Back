package com.example.myself_resume_analyzer.interview.service.impl;

import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.service.KnowledgeBaseService;
import com.example.myself_resume_analyzer.interview.dto.CreateInterviewRequestDTO;
import com.example.myself_resume_analyzer.interview.vo.QuestionVO;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.document.Document;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class QuestionServiceImplTest {

    private static final String AI_JSON = """
            {"questions":[
              {"question":"HashMap 的底层结构是什么？","category":"Java 基础"},
              {"question":"如何设计一个线程安全的缓存？","category":"并发"}
            ]}
            """;

    private AiChatService aiChatService;
    private KnowledgeBaseService knowledgeBaseService;
    private QuestionServiceImpl questionService;

    @BeforeEach
    void setUp() {
        aiChatService = mock(AiChatService.class);
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        questionService = new QuestionServiceImpl();
        ReflectionTestUtils.setField(questionService, "aiChatService", aiChatService);
        ReflectionTestUtils.setField(questionService, "knowledgeBaseService", knowledgeBaseService);
        ReflectionTestUtils.setField(questionService, "objectMapper", new ObjectMapper());
    }

    @Test
    void createQuestionStillSucceedsWhenRagSearchFails() throws Exception {
        when(knowledgeBaseService.searchQuestionsBySkillAndDifficulty("java-backend", "mid", 3))
                .thenThrow(new RuntimeException("HTTP 401 InvalidApiKey request_id=abc"));
        when(aiChatService.chat(anyString(), anyString())).thenReturn(AI_JSON);

        Result<List<QuestionVO>> result = questionService.createQuestion(request());

        assertEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        assertEquals(2, result.getData().size());
        assertEquals("HashMap 的底层结构是什么？", result.getData().get(0).getQuestion());
        assertEquals(0, result.getData().get(0).getQuestionIndex());
        assertEquals("并发", result.getData().get(1).getCategory());

        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiChatService).chat(anyString(), userPrompt.capture());
        assertFalse(userPrompt.getValue().contains("doc-rag-content"));
    }

    @Test
    void createQuestionKeepsRagContextWhenSearchWorks() throws Exception {
        when(knowledgeBaseService.searchQuestionsBySkillAndDifficulty("java-backend", "mid", 3))
                .thenReturn(List.of(new Document("doc-rag-content")));
        when(aiChatService.chat(anyString(), anyString())).thenReturn(AI_JSON);

        Result<List<QuestionVO>> result = questionService.createQuestion(request());

        assertEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        assertEquals(2, result.getData().size());
        ArgumentCaptor<String> userPrompt = ArgumentCaptor.forClass(String.class);
        verify(aiChatService).chat(anyString(), userPrompt.capture());
        assertTrue(userPrompt.getValue().contains("doc-rag-content"));
    }

    private CreateInterviewRequestDTO request() {
        CreateInterviewRequestDTO request = new CreateInterviewRequestDTO();
        request.setSkillId("java-backend");
        request.setDifficulty("mid");
        request.setQuestionCount(5);
        return request;
    }
}
