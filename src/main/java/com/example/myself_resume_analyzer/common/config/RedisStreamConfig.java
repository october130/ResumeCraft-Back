package com.example.myself_resume_analyzer.common.config;

import org.springframework.context.annotation.Configuration;

/**
 * Redis Stream 常量配置。
 */
@Configuration
public class RedisStreamConfig {

    /** 面试评估任务 Stream key */
    public static final String INTERVIEW_STREAM_KEY = "interview:stream";

    /** 面试评估消费者组 */
    public static final String INTERVIEW_GROUP_NAME = "interview:group";
}
