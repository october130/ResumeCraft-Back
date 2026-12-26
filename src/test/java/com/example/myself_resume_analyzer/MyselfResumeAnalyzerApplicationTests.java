package com.example.myself_resume_analyzer;

import com.aliyun.oss.OSS;
import com.example.myself_resume_analyzer.ai.service.AiChatService;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.config.RedisStreamConfig;
import com.example.myself_resume_analyzer.common.service.KnowledgeBaseService;
import com.example.myself_resume_analyzer.resume.dto.RegisterRequestDTO;
import com.example.myself_resume_analyzer.resume.service.UserService;
import com.example.myself_resume_analyzer.resume.vo.LoginVO;
import com.example.myself_resume_analyzer.support.TestServices;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.containers.MySQLContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.time.Duration;
import java.util.UUID;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.TimeUnit;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "zhida.integration", matches = "true")
@Testcontainers
@DirtiesContext
@SpringBootTest(classes = {MyselfResumeAnalyzerApplication.class, MyselfResumeAnalyzerApplicationTests.RedisClient.class},
        properties = "spring.config.location=classpath:/isolated-integration.properties")
class MyselfResumeAnalyzerApplicationTests {
    @Container
    static final GenericContainer<?> redis = TestServices.redis();
    @Container
    static final MySQLContainer<?> mysql = TestServices.mysql();

    @TestConfiguration(proxyBeanMethods = false)
    static class RedisClient {
        @Bean
        LettuceConnectionFactory redisConnectionFactory() {
            return new LettuceConnectionFactory(redis.getHost(), redis.getMappedPort(6379));
        }
    }

    @DynamicPropertySource
    static void containerProperties(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", mysql::getJdbcUrl);
        registry.add("spring.datasource.hikari.jdbc-url", mysql::getJdbcUrl);
        registry.add("spring.datasource.username", mysql::getUsername);
        registry.add("spring.datasource.password", mysql::getPassword);
        registry.add("spring.flyway.url", mysql::getJdbcUrl);
        registry.add("spring.flyway.user", mysql::getUsername);
        registry.add("spring.flyway.password", mysql::getPassword);
        registry.add("spring.data.redis.host", redis::getHost);
        registry.add("spring.data.redis.port", () -> redis.getMappedPort(6379));
        registry.add("spring.data.redis.database", () -> 0);
        String key = UUID.randomUUID().toString();
        registry.add("jwt.secret", () -> key);
        registry.add("ai.encryption-key", () -> key);
    }

    @MockitoBean private AiChatService ai;
    @MockitoBean private OSS oss;
    @MockitoBean private KnowledgeBaseService knowledgeBase;
    @Autowired private JdbcTemplate jdbc;
    @Autowired private StringRedisTemplate strings;
    @Autowired private UserService userService;
    @Autowired private RedisTemplate<String, Object> redisTemplate;

    @Test
    void contextLoads() {
        // 每次使用随机手机号，避免重复运行测试时因手机号已注册而失败
        String phone = "139" + String.format("%08d", ThreadLocalRandom.current().nextInt(100_000_000));
        RegisterRequestDTO registerRequest = new RegisterRequestDTO();
        registerRequest.setUsername("张三封");
        registerRequest.setPassword("12345");
        registerRequest.setPhone(phone);
        registerRequest.setEmail("zhangsanf@example.com");
        registerRequest.setCode("1234");
        // 先存一个验证码到 Redis
        String key = "sms:code:" + phone;
        try {
            redisTemplate.opsForValue().set(key, "1234", 5, TimeUnit.MINUTES);
            Result<LoginVO> result = userService.register(registerRequest);
            assertEquals(200, result.getCode());
            assertNotNull(result.getData());
            assertEquals(1, jdbc.queryForObject("SELECT COUNT(*) FROM user WHERE phone = ?", Integer.class, phone));
        } finally {
            redisTemplate.delete(key);
        }
    }

    @Test
    void schedulerDispatchesUnsentAndOrphanedEvaluationsAndConsumerAcknowledges() {
        String running = UUID.randomUUID().toString();
        String pending = UUID.randomUUID().toString();
        when(ai.chat(anyString(), anyString())).thenReturn("""
                {"scores":[],"overallScore":83,"overallFeedback":"done","strengths":[],"improvements":[]}
                """);
        jdbc.update("INSERT INTO interview_session (session_id, user_id, status, evaluate_status, evaluate_dispatch_at) "
                + "VALUES (?, 1, 'COMPLETED', 'RUNNING', NOW()), (?, 1, 'COMPLETED', 'PENDING', NOW())", running, pending);
        await().atMost(Duration.ofSeconds(40)).untilAsserted(() -> {
            assertEquals(2, jdbc.queryForObject("SELECT COUNT(*) FROM interview_session WHERE session_id IN (?, ?) "
                    + "AND status = 'EVALUATED' AND evaluate_status = 'COMPLETED' AND overall_score = 83 "
                    + "AND evaluate_owner IS NULL AND evaluate_dispatch_at IS NULL", Integer.class, running, pending));
            var summary = strings.opsForStream().pending(RedisStreamConfig.INTERVIEW_STREAM_KEY,
                    RedisStreamConfig.INTERVIEW_GROUP_NAME);
            assertNotNull(summary);
            assertEquals(0L, summary.getTotalPendingMessages());
        });
    }
}
