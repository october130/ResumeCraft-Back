package com.example.myself_resume_analyzer.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.common.exception.BusinessException;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.script.DefaultRedisScript;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Agent 对话会话记忆。
 *
 * <p>按 userId + conversationId 隔离存储在 Redis 中，只保留最近 N 轮对话，
 * 自动过期；Redis 异常时降级为无记忆对话，不阻断主流程。</p>
 */
@Slf4j
@Service
public class AgentConversationMemory {

    private static final String KEY_PREFIX = "agent:chat:history:";
    private static final DefaultRedisScript<Long> APPEND = new DefaultRedisScript<>("""
            if redis.call('GET', KEYS[2]) ~= ARGV[1] then return 0 end
            local history = cjson.decode(redis.call('GET', KEYS[1]) or '[]')
            table.insert(history, cjson.decode(ARGV[2]))
            table.insert(history, cjson.decode(ARGV[3]))
            while #history > tonumber(ARGV[4]) do table.remove(history, 1) end
            redis.call('SET', KEYS[1], cjson.encode(history), 'EX', ARGV[5])
            redis.call('EXPIRE', KEYS[2], ARGV[5])
            return 1
            """, Long.class);

    private static final String TRUNCATED_SUFFIX = "…（内容过长已截断）";
    private static final Pattern CONVERSATION_ID_PATTERN = Pattern.compile("^[A-Za-z0-9_-]{8,64}$");

    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Resource
    private ObjectMapper objectMapper;

    @Value("${agent.chat.max-history-turns:8}")
    private int maxHistoryTurns;

    @Value("${agent.chat.history-ttl-hours:24}")
    private long historyTtlHours;

    @Value("${agent.chat.max-answer-length:4000}")
    private int maxAnswerLength;

    /**
     * 校验已有会话 ID；为空时生成新的 UUID 会话 ID。
     */
    public String normalizeConversationId(String conversationId) {
        if (conversationId == null || conversationId.isBlank()) {
            return UUID.randomUUID().toString();
        }
        String trimmed = conversationId.trim();
        if (!CONVERSATION_ID_PATTERN.matcher(trimmed).matches()) {
            throw new BusinessException(ResultCode.PARAM_ERROR.getCode(), "conversationId 格式不合法");
        }
        return trimmed;
    }

    public List<Message> load(Long userId, String conversationId) {
        List<StoredMessage> stored = readStored(userId, conversationId);
        List<Message> messages = new ArrayList<>(stored.size());
        for (StoredMessage item : stored) {
            if ("user".equals(item.getRole())) {
                messages.add(new UserMessage(item.getContent()));
            } else if ("assistant".equals(item.getRole())) {
                messages.add(new AssistantMessage(item.getContent()));
            }
        }
        return messages;
    }

    public String generation(Long userId, String conversationId) {
        String versionKey = key(userId, conversationId) + ":generation";
        try {
            String candidate = UUID.randomUUID().toString();
            if (Boolean.TRUE.equals(stringRedisTemplate.opsForValue().setIfAbsent(versionKey, candidate,
                    Duration.ofHours(Math.max(1, historyTtlHours))))) return candidate;
            return stringRedisTemplate.opsForValue().get(versionKey);
        } catch (RuntimeException ex) {
            log.warn("读取会话版本失败", ex);
            return null;
        }
    }

    public void appendTurn(Long userId, String conversationId, String userText, String assistantText) {
        appendTurn(userId, conversationId, generation(userId, conversationId), userText, assistantText);
    }

    public void appendTurn(Long userId, String conversationId, String generation, String userText, String assistantText) {
        if (generation == null) return;
        String key = key(userId, conversationId);
        try {
            stringRedisTemplate.execute(APPEND, List.of(key, key + ":generation"), generation,
                    objectMapper.writeValueAsString(new StoredMessage("user", truncate(userText, 2000))),
                    objectMapper.writeValueAsString(new StoredMessage("assistant", truncate(assistantText, maxAnswerLength))),
                    String.valueOf(Math.max(1, maxHistoryTurns) * 2),
                    String.valueOf(Duration.ofHours(Math.max(1, historyTtlHours)).toSeconds()));
        } catch (Exception ex) {
            log.warn("保存会话历史失败", ex);
        }
    }

    private String truncate(String text, int maxLength) {
        if (text == null) {
            return null;
        }
        int limit = Math.max(1, maxLength);
        if (text.length() <= limit) {
            return text;
        }
        return text.substring(0, limit) + TRUNCATED_SUFFIX;
    }

    public void clear(Long userId, String conversationId) {
        String key = key(userId, conversationId);
        if (stringRedisTemplate.delete(List.of(key, key + ":generation")) == null) {
            throw new IllegalStateException("无法确认会话已清空");
        }
    }

    private List<StoredMessage> readStored(Long userId, String conversationId) {
        try {
            String json = stringRedisTemplate.opsForValue().get(key(userId, conversationId));
            if (json == null || json.isBlank()) {
                return new ArrayList<>();
            }
            List<StoredMessage> list = objectMapper.readValue(json, new TypeReference<List<StoredMessage>>() {
            });
            return list == null ? new ArrayList<>() : new ArrayList<>(list);
        } catch (Exception e) {
            log.warn("读取 Agent 对话历史失败，按无历史对话处理, userId={}, conversationId={}",
                    userId, conversationId, e);
            return new ArrayList<>();
        }
    }

    private String key(Long userId, String conversationId) {
        return KEY_PREFIX + userId + ":" + conversationId;
    }

    public static class StoredMessage {
        private String role;
        private String content;

        public StoredMessage() {
        }

        public StoredMessage(String role, String content) {
            this.role = role;
            this.content = content;
        }

        public String getRole() {
            return role;
        }

        public void setRole(String role) {
            this.role = role;
        }

        public String getContent() {
            return content;
        }

        public void setContent(String content) {
            this.content = content;
        }
    }
}
