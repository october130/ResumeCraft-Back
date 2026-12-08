package com.example.myself_resume_analyzer.common.exception;

import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import lombok.extern.slf4j.Slf4j;
import org.springframework.validation.FieldError;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

@RestControllerAdvice
@Slf4j
public class GlobalExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public Result handleBusinessException(BusinessException e) {
        return Result.error(e.getCode(), e.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public Result handleMethodArgumentNotValid(MethodArgumentNotValidException e) {
        FieldError fieldError = e.getBindingResult().getFieldError();
        String message = fieldError == null ? "参数错误" : fieldError.getDefaultMessage();
        return Result.error(ResultCode.PARAM_ERROR.getCode(), message);
    }

    @ExceptionHandler(Exception.class)
    public Result handleException(Exception e) {
        // 业务代码可能把 BusinessException 包装成 RuntimeException，这里沿 cause 链找回原始错误码
        Throwable cause = e.getCause();
        while (cause != null) {
            if (cause instanceof BusinessException businessException) {
                return Result.error(businessException.getCode(), businessException.getMessage());
            }
            cause = cause.getCause();
        }
        log.error("服务器内部错误: ", e);
        return Result.error(e.getMessage());
    }
}
