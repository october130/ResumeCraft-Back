package com.example.myself_resume_analyzer.support;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.data.redis.connection.lettuce.LettuceConnectionFactory;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import org.testcontainers.containers.GenericContainer;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;

import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

@Testcontainers
public abstract class IsolatedRedisTest {
    @Container
    private static final GenericContainer<?> REDIS = TestServices.redis();
    private final Set<String> keys = ConcurrentHashMap.newKeySet();
    private LettuceConnectionFactory factory;
    protected StringRedisTemplate template;

    @BeforeEach
    protected final void openRedis() {
        factory = new LettuceConnectionFactory(REDIS.getHost(), REDIS.getMappedPort(6379));
        factory.afterPropertiesSet();
        String prefix = "zhida_it:" + UUID.randomUUID() + ":";
        template = new StringRedisTemplate(factory);
        template.setKeySerializer(new StringRedisSerializer() {
            @Override
            public byte[] serialize(String key) {
                keys.add(key);
                return super.serialize(prefix + key);
            }
        });
        template.afterPropertiesSet();
    }

    @AfterEach
    protected final void closeRedis() {
        try {
            if (!keys.isEmpty()) template.delete(Set.copyOf(keys));
        } finally {
            if (factory != null) factory.destroy();
        }
    }
}
