package com.example.myself_resume_analyzer.agent.tool;

import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.core.read.ListAppender;
import com.example.myself_resume_analyzer.support.IsolatedRedisTest;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.LoggerFactory;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.List;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

@EnabledIfSystemProperty(named = "zhida.integration", matches = "true")
class AgentToolGuardTest extends IsolatedRedisTest {

    private AgentToolGuard guard;

    @BeforeEach
    void setUp() {
        guard = new AgentToolGuard();
        ReflectionTestUtils.setField(guard, "stringRedisTemplate", template);
        ReflectionTestUtils.setField(guard, "maxToolCallsPerMinute", 2);
    }

    @Test
    void perUserQuotaCountsInCurrentMinuteWithTtl() {
        assertTrue(guard.acquireUserToolQuota(42L));
        assertTrue(guard.acquireUserToolQuota(42L));
        assertFalse(guard.acquireUserToolQuota(42L));
        assertTrue(guard.acquireUserToolQuota(43L), "quota is per user");

        String key = "agent:tool:rate:42:" + (System.currentTimeMillis() / 60_000L);
        assertEquals("3", template.opsForValue().get(key));
        Long ttl = template.getExpire(key, TimeUnit.SECONDS);
        assertNotNull(ttl);
        assertTrue(ttl > 0 && ttl <= 120);
    }

    @Test
    void auditLogContainsFieldsAndTruncatesInputSummary() {
        Logger logger = (Logger) LoggerFactory.getLogger("AGENT_AUDIT");
        ListAppender<ILoggingEvent> appender = new ListAppender<>();
        appender.start();
        logger.addAppender(appender);
        try {
            String longInput = "A".repeat(130);
            guard.record(7L, "conv-1", "get_my_resume", longInput, 15L, "submitted", "detail-x");
            guard.record(8L, "conv-2", "search_career_knowledge", "a\nb\tc", 3L, "success", null);

            List<ILoggingEvent> events = appender.list;
            assertEquals(2, events.size());
            String first = events.get(0).getFormattedMessage();
            assertTrue(first.contains("userId=7"));
            assertTrue(first.contains("conversationId=conv-1"));
            assertTrue(first.contains("tool=get_my_resume"));
            assertTrue(first.contains("durationMs=15"));
            assertTrue(first.contains("status=submitted"));
            assertTrue(first.contains("detail=detail-x"));
            assertTrue(first.contains("inputSummary=" + "A".repeat(120) + "..."), "summary must be truncated at 120");
            assertFalse(first.contains("A".repeat(121)), "must not log full long input");
            String second = events.get(1).getFormattedMessage();
            assertTrue(second.contains("inputSummary=a b c"), "whitespace should be collapsed");
        } finally {
            logger.detachAppender(appender);
        }
    }
}
