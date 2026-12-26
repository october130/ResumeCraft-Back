package com.example.myself_resume_analyzer.ai.helper;

import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class AiHelperTest {

    private AiChatService aiChatService;
    private AiHelper aiHelper;

    @BeforeEach
    void setUp() {
        aiChatService = mock(AiChatService.class);
        aiHelper = new AiHelper();
        ReflectionTestUtils.setField(aiHelper, "aiChatService", aiChatService);
    }

    @Test
    void answerCallsAiChatServiceWithSystemPromptAndTrimmedQuestion() {
        when(aiChatService.chat(eq(AiHelper.SYSTEM_PROMPT), eq("讲讲 HashMap 底层原理")))
                .thenReturn("HashMap 基于数组+链表+红黑树...");

        String answer = aiHelper.answer("  讲讲 HashMap 底层原理  ");

        assertEquals("HashMap 基于数组+链表+红黑树...", answer);
        verify(aiChatService).chat(AiHelper.SYSTEM_PROMPT, "讲讲 HashMap 底层原理");
    }

    @Test
    void blankQuestionIsRejectedWithoutCallingAi() {
        BusinessException ex = assertThrows(BusinessException.class, () -> aiHelper.answer("   "));

        assertEquals(ResultCode.PARAM_ERROR.getCode(), ex.getCode());
        verifyNoInteractions(aiChatService);
    }

    @Test
    void noAvailableModelErrorIsPassedThrough() {
        when(aiChatService.chat(eq(AiHelper.SYSTEM_PROMPT), eq("问题")))
                .thenThrow(new BusinessException(ResultCode.AI_NO_AVAILABLE_MODEL.getCode(),
                        ResultCode.AI_NO_AVAILABLE_MODEL.getMessage()));

        BusinessException ex = assertThrows(BusinessException.class, () -> aiHelper.answer("问题"));

        assertEquals(ResultCode.AI_NO_AVAILABLE_MODEL.getCode(), ex.getCode());
        assertEquals(ResultCode.AI_NO_AVAILABLE_MODEL.getMessage(), ex.getMessage());
    }

    @Test
    void upstreamErrorDetailsAreNotLeakedToCaller() {
        when(aiChatService.chat(eq(AiHelper.SYSTEM_PROMPT), eq("问题")))
                .thenThrow(new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(),
                        "401 from https://secret-provider/v1 key=sk-123456"));

        BusinessException ex = assertThrows(BusinessException.class, () -> aiHelper.answer("问题"));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getMessage(), ex.getMessage());
        assertFalse(ex.getMessage().contains("secret-provider"));
        assertFalse(ex.getMessage().contains("sk-"));
    }

    @Test
    void unexpectedExceptionBecomesGenericAiUpstreamError() {
        when(aiChatService.chat(eq(AiHelper.SYSTEM_PROMPT), eq("问题")))
                .thenThrow(new IllegalStateException("internal socket failure"));

        BusinessException ex = assertThrows(BusinessException.class, () -> aiHelper.answer("问题"));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getMessage(), ex.getMessage());
    }

    @Test
    void blankAnswerFromAiBecomesGenericError() {
        when(aiChatService.chat(eq(AiHelper.SYSTEM_PROMPT), eq("问题"))).thenReturn("  ");

        BusinessException ex = assertThrows(BusinessException.class, () -> aiHelper.answer("问题"));

        assertEquals(ResultCode.AI_UPSTREAM_ERROR.getCode(), ex.getCode());
    }
}
