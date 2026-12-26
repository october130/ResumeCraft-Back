package com.example.myself_resume_analyzer.agent.service;

import com.example.myself_resume_analyzer.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.script.RedisScript;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

/**
 * 适配新版 Lua 原子追加 + generation 乐观并发协议的单元测试替身。
 */
class AgentConversationMemoryTest {

    private AgentConversationMemory memory;
    private StringRedisTemplate redisTemplate;
    private final AtomicReference<Object[]> lastAppendArgs = new AtomicReference<>();

    @BeforeEach
    @SuppressWarnings("unchecked")
    void setUp() {
        memory = new AgentConversationMemory();
        redisTemplate = mock(StringRedisTemplate.class);
        when(redisTemplate.execute(any(RedisScript.class), anyList(), any(), any(), any(), any(), any()))
                .thenAnswer(inv -> {
                    lastAppendArgs.set(inv.getArguments());
                    return 1L;
                });

        ReflectionTestUtils.setField(memory, "stringRedisTemplate", redisTemplate);
        ReflectionTestUtils.setField(memory, "objectMapper", new ObjectMapper());
        ReflectionTestUtils.setField(memory, "maxHistoryTurns", 2);
        ReflectionTestUtils.setField(memory, "historyTtlHours", 24L);
        ReflectionTestUtils.setField(memory, "maxAnswerLength", 10);
    }

    @Test
    void normalizeConversationIdGeneratesUuidWhenBlank() {
        String generated = memory.normalizeConversationId("  ");
        assertTrue(generated.matches("^[A-Za-z0-9_-]{8,64}$"));
    }

    @Test
    void normalizeConversationIdRejectsIllegalValue() {
        assertThrows(BusinessException.class, () -> memory.normalizeConversationId("bad id!"));
        assertThrows(BusinessException.class, () -> memory.normalizeConversationId("short"));
        assertDoesNotThrow(() -> memory.normalizeConversationId("valid-ID_12345678"));
    }

    @Test
    void appendTurnPassesTruncatedJsonAndWindowToAtomicScript() {
        memory.appendTurn(7L, "conv-12345678", "gen-1", "hello", "1234567890abcdefXYZ");

        Object[] args = lastAppendArgs.get();
        assertEquals(java.util.List.of("agent:chat:history:7:conv-12345678",
                "agent:chat:history:7:conv-12345678:generation"), args[1]);
        assertEquals("gen-1", args[2]);
        assertEquals("86400", args[6]);
        String userJson = String.valueOf(args[3]);
        String assistantJson = String.valueOf(args[4]);
        assertTrue(userJson.contains("hello"));
        assertTrue(assistantJson.contains("1234567890"));
        assertTrue(assistantJson.contains("已截断"));
        assertFalse(assistantJson.contains("abcdefXYZ"));
        assertEquals("4", String.valueOf(args[5]), "max messages = turns * 2");
    }

    @Test
    @SuppressWarnings("unchecked")
    void clearReturnsFailureWhenRedisDeleteReturnsNull() {
        when(redisTemplate.delete(anyList())).thenReturn(null);
        assertThrows(IllegalStateException.class, () -> memory.clear(7L, "conv-12345678"));
        when(redisTemplate.delete(anyList())).thenReturn(2L);
        assertDoesNotThrow(() -> memory.clear(7L, "conv-12345678"));
    }
}
