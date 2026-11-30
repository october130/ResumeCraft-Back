package com.example.myself_resume_analyzer.common.exception;

import com.example.myself_resume_analyzer.common.Result.ResultCode;
import lombok.Getter;

@Getter
public class ChallengeException extends RuntimeException {

    private final ResultCode resultCode;

    public ChallengeException(ResultCode resultCode) {
        super(resultCode.getMessage());
        this.resultCode = resultCode;
    }
}
