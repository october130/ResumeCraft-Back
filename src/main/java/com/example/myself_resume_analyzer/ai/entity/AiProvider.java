package com.example.myself_resume_analyzer.ai.entity;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.ToString;

import java.time.LocalDateTime;

@Data
@TableName("ai_provider")
public class AiProvider {

    @TableId(type = IdType.AUTO)
    private Long id;

    private String providerCode;
    private String providerName;
    private String protocol;
    private String baseUrl;

    @ToString.Exclude
    private String apiKeyEncrypted;

    private String apiKeyHint;
    private Integer enabled;
    private Integer sort;
    private String remark;
    private LocalDateTime lastTestTime;
    private Integer lastTestSuccess;
    private String lastTestError;
    private LocalDateTime createTime;
    private LocalDateTime updateTime;
}
