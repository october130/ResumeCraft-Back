package com.example.myself_resume_analyzer.agent.controller;

import com.example.myself_resume_analyzer.agent.service.AgentConversationMemory;
import com.example.myself_resume_analyzer.agent.tool.AgentToolGuard;
import com.example.myself_resume_analyzer.agent.tool.ResumeTools;
import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import com.example.myself_resume_analyzer.common.exception.GlobalExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.util.ArrayList;
import java.util.Map;
import java.util.function.Consumer;

import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.asyncDispatch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

class AgentControllerSseTest {

    private AiChatService aiChatService;
    private AgentConversationMemory memory;
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        aiChatService = mock(AiChatService.class);
        memory = mock(AgentConversationMemory.class);
        AgentController controller = new AgentController();
        ReflectionTestUtils.setField(controller, "aiChatService", aiChatService);
        ReflectionTestUtils.setField(controller, "resumeTools", new ResumeTools());
        ReflectionTestUtils.setField(controller, "conversationMemory", memory);
        ReflectionTestUtils.setField(controller, "toolGuard", mock(AgentToolGuard.class));
        ReflectionTestUtils.setField(controller, "maxToolCalls", 2);
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new GlobalExceptionHandler())
                .build();
        when(memory.normalizeConversationId("conv-12345678")).thenReturn("conv-12345678");
        when(memory.generation(1L, "conv-12345678")).thenReturn("gen-1");
        when(memory.load(1L, "conv-12345678")).thenReturn(new ArrayList<Message>());
    }

    @Test
    void streamEndpointEmitsDeltaAndDoneEventsAndPersistsOnce() throws Exception {
        when(aiChatService.streamWithTools(isNull(), anyString(), anyList(), anyList(), anyMap(), any()))
                .thenAnswer(inv -> {
                    Consumer<String> onDelta = inv.getArgument(5);
                    onDelta.accept("你");
                    onDelta.accept("好");
                    return "你好";
                });

        MvcResult mvcResult = mockMvc.perform(post("/api/agent/chat/stream")
                        .requestAttr("userId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"conversationId\":\"conv-12345678\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult done = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn();

        String body = new String(done.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("event:delta"), body);
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("你"), body);
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("好"), body);
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("event:done"), body);
        org.junit.jupiter.api.Assertions.assertTrue(body.contains("conv-12345678"), body);
        // 两个 delta 事件 + 一个 done 事件（真增量逐块推送，而不是合成一条）
        int deltaCount = body.split("event:delta", -1).length - 1;
        org.junit.jupiter.api.Assertions.assertEquals(2, deltaCount, "expected two separate delta events: " + body);
        verify(memory).appendTurn(1L, "conv-12345678", "gen-1", "hi", "你好");
    }

    @Test
    void streamEndpointEmitsSafeErrorEventWithoutSavingTurn() throws Exception {
        when(aiChatService.streamWithTools(isNull(), anyString(), anyList(), anyList(), anyMap(), any()))
                .thenThrow(new BusinessException(ResultCode.AI_UPSTREAM_ERROR.getCode(),
                        ResultCode.AI_UPSTREAM_ERROR.getMessage()));

        MvcResult mvcResult = mockMvc.perform(post("/api/agent/chat/stream")
                        .requestAttr("userId", 1L)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hi\",\"conversationId\":\"conv-12345678\"}"))
                .andExpect(request().asyncStarted())
                .andReturn();
        MvcResult errResult = mockMvc.perform(asyncDispatch(mvcResult))
                .andExpect(status().isOk())
                .andReturn();
        String errBody = new String(errResult.getResponse().getContentAsByteArray(), java.nio.charset.StandardCharsets.UTF_8);
        org.junit.jupiter.api.Assertions.assertTrue(errBody.contains("event:error"), errBody);
        org.junit.jupiter.api.Assertions.assertTrue(errBody.contains("AI 服务暂时不可用，请稍后重试"), errBody);
        org.junit.jupiter.api.Assertions.assertFalse(errBody.contains("InvalidApiKey"), errBody);

        verify(memory, never()).appendTurn(anyLong(), anyString(), anyString(), anyString(), anyString());
    }
}
