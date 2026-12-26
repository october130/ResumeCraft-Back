package com.example.myself_resume_analyzer.interview.controller;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.interview.dto.SubmitAnswerRequestDTO;
import com.example.myself_resume_analyzer.interview.service.SessionService;
import com.example.myself_resume_analyzer.interview.vo.SubmitAnswerResponseVO;
import jakarta.servlet.http.HttpServletRequest;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class InterviewControllerTest {

    @Test
    void submitAnswerRejectsMismatchedPathAndBodySessionId() {
        SessionService sessionService = mock(SessionService.class);
        InterviewController controller = controllerWith(sessionService);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("userId")).thenReturn(1L);

        Result<SubmitAnswerResponseVO> result = controller.submitAnswer(
                "path-session", answerRequest("body-session"), request);

        assertNotEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        verifyNoInteractions(sessionService);
    }

    @Test
    void submitAnswerDelegatesWhenSessionIdsMatch() {
        SessionService sessionService = mock(SessionService.class);
        InterviewController controller = controllerWith(sessionService);
        HttpServletRequest request = mock(HttpServletRequest.class);
        when(request.getAttribute("userId")).thenReturn(1L);
        SubmitAnswerRequestDTO dto = answerRequest("session-1");
        when(sessionService.submitAnswer(dto, 1L))
                .thenReturn(Result.success((SubmitAnswerResponseVO) null));

        Result<SubmitAnswerResponseVO> result = controller.submitAnswer("session-1", dto, request);

        assertEquals(ResultCode.SUCCESS.getCode(), result.getCode());
        verify(sessionService).submitAnswer(dto, 1L);
    }

    private static InterviewController controllerWith(SessionService sessionService) {
        InterviewController controller = new InterviewController();
        ReflectionTestUtils.setField(controller, "sessionService", sessionService);
        return controller;
    }

    private static SubmitAnswerRequestDTO answerRequest(String sessionId) {
        SubmitAnswerRequestDTO dto = new SubmitAnswerRequestDTO();
        dto.setSessionId(sessionId);
        dto.setQuestionIndex(0);
        dto.setAnswer("my answer");
        return dto;
    }
}
