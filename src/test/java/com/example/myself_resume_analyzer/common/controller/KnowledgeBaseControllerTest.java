package com.example.myself_resume_analyzer.common.controller;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.service.KnowledgeBaseService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class KnowledgeBaseControllerTest {

    private KnowledgeBaseService knowledgeBaseService;
    private KnowledgeBaseController controller;

    @BeforeEach
    void setUp() {
        knowledgeBaseService = mock(KnowledgeBaseService.class);
        controller = new KnowledgeBaseController();
        ReflectionTestUtils.setField(controller, "knowledgeBaseService", knowledgeBaseService);
    }

    @Test
    void searchReturnsFriendlyErrorWhenEmbeddingUnavailable() {
        when(knowledgeBaseService.searchJdBySkill("java-backend", 3))
                .thenThrow(new RuntimeException("HTTP 401 - {\"code\":\"InvalidApiKey\",\"request_id\":\"abc\"}"));

        Result<List<Map<String, Object>>> result = controller.search("java-backend", "jd", 3);

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), result.getCode());
        assertEquals("知识库检索暂时不可用，请稍后重试", result.getMessage());
        assertFalse(result.getMessage().contains("InvalidApiKey"));
    }

    @Test
    void searchReturnsDocumentsWhenEmbeddingWorks() {
        when(knowledgeBaseService.searchJdBySkill("java-backend", 3))
                .thenReturn(List.of(new Document("java jd content")));

        Result<List<Map<String, Object>>> result = controller.search("java-backend", "jd", 3);

        assertEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        assertEquals(1, result.getData().size());
        assertEquals("java jd content", result.getData().get(0).get("content"));
    }
}
