package com.example.myself_resume_analyzer.ai.vo;

import lombok.Data;

import java.time.LocalDateTime;

@Data
public class AiProviderVO {

    private Long id;
    private String providerCode;
    private String providerName;
    private String protocol;
    private String baseUrl;
    /** 脱敏后的 Key，永不返回明文/密文 */
    private String apiKeyMasked;
    private Boolean hasApiKey;
    private Integer enabled;
    private Integer sort;
    private String remark;
    private LocalDateTime lastTestTime;
    private Integer lastTestSuccess;
    private String lastTestError;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
