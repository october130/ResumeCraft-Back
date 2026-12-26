package com.example.myself_resume_analyzer.ai.dto;

import lombok.Data;

@Data
public class AiConnectionTestDTO {

    /** 为空时使用该 Provider 下默认/第一个启用模型 */
    private String modelName;
}
