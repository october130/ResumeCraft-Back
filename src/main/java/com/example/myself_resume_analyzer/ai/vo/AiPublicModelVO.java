package com.example.myself_resume_analyzer.ai.vo;

import lombok.Data;

/**
 * 普通用户可见的模型信息，不含 Provider 地址与密钥。
 */
@Data
public class AiPublicModelVO {

    private Long id;
    private String providerName;
    private String modelName;
    private String displayName;
    private Integer isDefault;
    private Integer supportsStream;
    private Integer supportsTool;
    private Integer supportsVision;
}
