package com.example.myself_resume_analyzer.agent.service;

import com.example.myself_resume_analyzer.common.exception.BusinessException;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.myself_resume_analyzer.support.IsolatedRedisTest;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.messages.Message;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

@EnabledIfSystemProperty(named = "zhida.integration", matches = "true")
class AgentConversationMemoryRedisTest extends IsolatedRedisTest {

    private AgentConversationMemory memory;

    @BeforeEach
    void setUp() {
        memory = new MemoryBuilder()
                .turns(100).ttlHours(24).maxAnswer(100).build();
    }

    @Test
    void concurrentAppendIsAtomicAndLosesNoTurns() throws Exception {
        int threads = 20;
        String conversationId = "conv-concurrent-1";
        String generation = memory.generation(9L, conversationId);
        assertTrue(generation != null && !generation.isBlank());

        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch ready = new CountDownLatch(threads);
        CountDownLatch go = new CountDownLatch(1);
        List<Future<?>> futures = new ArrayList<>();
        try {
            for (int i = 0; i < threads; i++) {
                int idx = i;
                futures.add(pool.submit(() -> {
                    ready.countDown();
                    try {
                        go.await(10, TimeUnit.SECONDS);
                    } catch (InterruptedException e) {
                        Thread.currentThread().interrupt();
                    }
                    memory.appendTurn(9L, conversationId, generation, "u-" + idx, "a-" + idx);
                }));
            }
            assertTrue(ready.await(10, TimeUnit.SECONDS));
            go.countDown();
            for (Future<?> f : futures) f.get(30, TimeUnit.SECONDS);
        } finally {
            go.countDown();
            pool.shutdownNow();
        }

        List<Message> loaded = memory.load(9L, conversationId);
        assertEquals(threads * 2, loaded.size(), "all concurrent turns must be persisted");
        Set<String> users = ConcurrentHashMap.newKeySet();
        Set<String> assistants = ConcurrentHashMap.newKeySet();
        for (int i = 0; i < loaded.size(); i += 2) {
            assertEquals("user", loaded.get(i).getMessageType().name().toLowerCase());
            assertEquals("assistant", loaded.get(i + 1).getMessageType().name().toLowerCase());
            users.add(loaded.get(i).getText());
            assistants.add(loaded.get(i + 1).getText());
        }
        assertEquals(threads, users.size());
        assertEquals(threads, assistants.size());
    }

    @Test
    void truncationTrimAndTtlAreApplied() {
        memory = new MemoryBuilder().turns(2).ttlHours(24).maxAnswer(10).build();
        memory.appendTurn(7L, "conv-trim-123", "u1", "a1");
        memory.appendTurn(7L, "conv-trim-123", "u2", "a2");
        memory.appendTurn(7L, "conv-trim-123", "u3", "1234567890abcdefXYZ");

        List<Message> loaded = memory.load(7L, "conv-trim-123");
        assertEquals(4, loaded.size());
        assertEquals("u2", loaded.get(0).getText());
        assertEquals("u3", loaded.get(2).getText());
        String lastAnswer = loaded.get(3).getText();
        assertTrue(lastAnswer.startsWith("1234567890"));
        assertTrue(lastAnswer.contains("已截断"));
        Long historyTtl = template.getExpire("agent:chat:history:7:conv-trim-123", TimeUnit.SECONDS);
        Long generationTtl = template.getExpire("agent:chat:history:7:conv-trim-123:generation", TimeUnit.SECONDS);
        assertTrue(historyTtl != null && historyTtl > 0, "history TTL missing");
        assertTrue(generationTtl != null && generationTtl > 0, "generation TTL missing");
    }

    @Test
    void clearInvalidatesStaleGenerationAndIsolatesUsers() {
        String conv = "conv-clear-123";
        String genA = memory.generation(1L, conv);
        memory.appendTurn(1L, conv, genA, "hello", "world");
        assertEquals(2, memory.load(1L, conv).size());

        memory.clear(1L, conv);
        assertTrue(memory.load(1L, conv).isEmpty());

        // 清空后，持有旧 generation 的并发写请求不能把旧上下文写回
        memory.appendTurn(1L, conv, genA, "stale", "stale-answer");
        assertTrue(memory.load(1L, conv).isEmpty(), "stale generation write after clear must be dropped");

        String newGen = memory.generation(1L, conv);
        assertTrue(!genA.equals(newGen));
        memory.appendTurn(1L, conv, newGen, "fresh", "fresh-answer");
        assertEquals(2, memory.load(1L, conv).size());

        // 其他用户相同 conversationId 不受影响
        String genOther = memory.generation(2L, conv);
        memory.appendTurn(2L, conv, genOther, "other", "other-answer");
        memory.clear(1L, conv);
        assertEquals(2, memory.load(2L, conv).size());
        assertTrue(memory.load(1L, conv).isEmpty());
    }

    @Test
    @SuppressWarnings("unchecked")
    void clearFailureIsVisible() {
        AgentConversationMemory mocked = new AgentConversationMemory();
        StringRedisTemplate redis = mock(StringRedisTemplate.class);
        when(redis.delete(anyList())).thenReturn(null);
        ReflectionTestUtils.setField(mocked, "stringRedisTemplate", redis);
        assertThrows(IllegalStateException.class, () -> mocked.clear(1L, "conv-error-1"));
    }

    @Test
    void normalizeConversationIdRules() {
        assertTrue(memory.normalizeConversationId("  ").matches("^[A-Za-z0-9_-]{8,64}$"));
        assertEquals("valid-ID_12345678", memory.normalizeConversationId("  valid-ID_12345678  "));
        assertThrows(BusinessException.class, () -> memory.normalizeConversationId("bad id!"));
        assertThrows(BusinessException.class, () -> memory.normalizeConversationId("short"));
    }

    private final class MemoryBuilder {
        private int turns;
        private long ttlHours;
        private int maxAnswer;

        MemoryBuilder turns(int v) { turns = v; return this; }
        MemoryBuilder ttlHours(long v) { ttlHours = v; return this; }
        MemoryBuilder maxAnswer(int v) { maxAnswer = v; return this; }

        AgentConversationMemory build() {
            AgentConversationMemory m = new AgentConversationMemory();
            ReflectionTestUtils.setField(m, "stringRedisTemplate", template);
            ReflectionTestUtils.setField(m, "objectMapper", new ObjectMapper());
            ReflectionTestUtils.setField(m, "maxHistoryTurns", turns);
            ReflectionTestUtils.setField(m, "historyTtlHours", ttlHours);
            ReflectionTestUtils.setField(m, "maxAnswerLength", maxAnswer);
            return m;
        }
    }
}
