package com.example.myself_resume_analyzer.resume.service.impl;

import com.baomidou.mybatisplus.core.conditions.Wrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.agent.tool.ResumeTools;
import com.example.myself_resume_analyzer.common.Result.Result;
import com.example.myself_resume_analyzer.common.Result.ResultCode;
import com.example.myself_resume_analyzer.resume.entity.ResumeRecord;
import com.example.myself_resume_analyzer.resume.mapper.ResumeRecordMapper;
import com.example.myself_resume_analyzer.resume.service.ResumeAsyncService;
import com.example.myself_resume_analyzer.resume.service.ResumeService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.data.redis.core.ValueOperations;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

class ResumeReanalyzeIdempotencyTest {

    private ResumeRecordMapper resumeRecordMapper;
    private ResumeAsyncService resumeAsyncService;
    private ResumeServiceImpl resumeService;

    @BeforeEach
    void setUp() {
        resumeRecordMapper = mock(ResumeRecordMapper.class);
        resumeAsyncService = mock(ResumeAsyncService.class);
        resumeService = new ResumeServiceImpl();
        ReflectionTestUtils.setField(resumeService, "resumeRecordMapper", resumeRecordMapper);
        ReflectionTestUtils.setField(resumeService, "resumeParseAsyncService", resumeAsyncService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void directReanalyzeClaimsOnceViaConditionalUpdate() {
        ResumeRecord record = ownedFailedRecord();
        when(resumeRecordMapper.selectById(1L)).thenReturn(record);
        when(resumeRecordMapper.update(isNull(), any(Wrapper.class))).thenReturn(1, 0);

        Result<String> first = resumeService.reanalyze(1L, 10L);
        Result<String> second = resumeService.reanalyze(1L, 10L);

        assertEquals(ResultCode.SUCCESS.getCode(), first.getCode());
        assertTrue(second.getCode() != ResultCode.SUCCESS.getCode());
        assertTrue(second.getMessage().contains("只有失败状态"));
        verify(resumeAsyncService, times(1)).reanalyzeAsync(1L, 10L);

        ArgumentCaptor<Wrapper<ResumeRecord>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(resumeRecordMapper, times(2)).update(isNull(), wrapperCaptor.capture());
        String sqlSet = ((UpdateWrapper<ResumeRecord>) wrapperCaptor.getValue()).getSqlSet();
        assertTrue(sqlSet.contains("parse_status"), "claim must conditionally set parse_status: " + sqlSet);
        String segment = wrapperCaptor.getValue().getSqlSegment();
        assertTrue(segment.contains("parse_status"), "claim must require parse_status: " + segment);
    }

    @Test
    @SuppressWarnings("unchecked")
    void directReanalyzeRejectsOtherUsersResume() {
        ResumeRecord record = ownedFailedRecord();
        record.setUserId(99L);
        when(resumeRecordMapper.selectById(1L)).thenReturn(record);

        Result<String> result = resumeService.reanalyze(1L, 10L);

        assertTrue(result.getCode() != ResultCode.SUCCESS.getCode());
        verify(resumeRecordMapper, never()).update(isNull(), any(Wrapper.class));
        verifyNoInteractions(resumeAsyncService);
    }

    @Test
    @SuppressWarnings("unchecked")
    void dispatchFailureRevertsClaimToFailedStatusAndRethrows() {
        ResumeRecord record = ownedFailedRecord();
        when(resumeRecordMapper.selectById(1L)).thenReturn(record);
        when(resumeRecordMapper.update(isNull(), any(Wrapper.class))).thenReturn(1, 1);
        doThrow(new RuntimeException("executor rejected")).when(resumeAsyncService).reanalyzeAsync(1L, 10L);

        assertThrows(RuntimeException.class, () -> resumeService.reanalyze(1L, 10L));

        ArgumentCaptor<Wrapper<ResumeRecord>> wrapperCaptor = ArgumentCaptor.forClass(Wrapper.class);
        verify(resumeRecordMapper, times(2)).update(isNull(), wrapperCaptor.capture());
        // 第二次 update 为回退，将 parse_status=1 恢复为 3
        UpdateWrapper<ResumeRecord> rollback = (UpdateWrapper<ResumeRecord>) wrapperCaptor.getAllValues().get(1);
        assertTrue(rollback.getSqlSet().contains("parse_status"));
        assertTrue(rollback.getSqlSegment().contains("parse_status"), "rollback must guard parse_status=1");
    }

    @Test
    @SuppressWarnings("unchecked")
    void toolEntryUsesRedisLockAndReleasesOnFailure() {
        AgentToolEnvironment env = AgentToolEnvironment.create();
        env.resumeRecordMapper = mock(ResumeRecordMapper.class);
        env.resumeService = mock(ResumeService.class);
        env.stringRedisTemplate = mock(StringRedisTemplate.class);
        ValueOperations<String, String> valueOps = mock(ValueOperations.class);
        when(env.stringRedisTemplate.opsForValue()).thenReturn(valueOps);
        ResumeTools tools = env.build();
        ResumeRecord record = ownedFailedRecord();
        when(env.resumeRecordMapper.selectById(1L)).thenReturn(record);
        ToolContext ctx = new ToolContext(Map.of("userId", 10L));
        String lockKey = "agent:reanalyze:lock:1";

        // 第一次成功提交并持有锁
        when(valueOps.setIfAbsent(eq(lockKey), eq("10"), any(Duration.class))).thenReturn(true);
        when(env.resumeService.reanalyze(1L, 10L))
                .thenReturn(Result.success("开始重新分析，请稍等一会"));
        Map<String, Object> first = tools.reanalyzeMyResume(1L, ctx);
        assertEquals(Boolean.TRUE, first.get("success"));

        // 第二次并发/重复调用：lock 已存在 -> 不再调用 service
        when(valueOps.setIfAbsent(eq(lockKey), eq("10"), any(Duration.class))).thenReturn(false);
        Map<String, Object> second = tools.reanalyzeMyResume(1L, ctx);
        assertEquals(Boolean.FALSE, second.get("success"));
        verify(env.resumeService, times(1)).reanalyze(1L, 10L);

        // 失败时释放锁，允许后续重试
        when(valueOps.setIfAbsent(eq(lockKey), eq("10"), any(Duration.class))).thenReturn(true);
        when(env.resumeService.reanalyze(1L, 10L))
                .thenReturn(Result.error("只有失败状态下才可以重新进行简历解析"));
        Map<String, Object> failed = tools.reanalyzeMyResume(1L, ctx);
        assertEquals(Boolean.FALSE, failed.get("success"));
        verify(env.stringRedisTemplate).delete(lockKey);
    }

    @Test
    void toolEntryRejectsNotFailedResumeWithoutAcquiringLock() {
        AgentToolEnvironment env = AgentToolEnvironment.create();
        env.resumeRecordMapper = mock(ResumeRecordMapper.class);
        env.resumeService = mock(ResumeService.class);
        env.stringRedisTemplate = mock(StringRedisTemplate.class);
        ResumeTools tools = env.build();
        ResumeRecord record = ownedFailedRecord();
        record.setParseStatus(2);
        when(env.resumeRecordMapper.selectById(1L)).thenReturn(record);

        Map<String, Object> result = tools.reanalyzeMyResume(1L, new ToolContext(Map.of("userId", 10L)));

        assertEquals(Boolean.FALSE, result.get("success"));
        assertTrue(String.valueOf(result.get("message")).contains("只有解析失败"));
        verifyNoInteractions(env.stringRedisTemplate, env.resumeService);
    }

    @Test
    void toolEntryRejectsForeignResume() {
        AgentToolEnvironment env = AgentToolEnvironment.create();
        env.resumeRecordMapper = mock(ResumeRecordMapper.class);
        env.resumeService = mock(ResumeService.class);
        env.stringRedisTemplate = mock(StringRedisTemplate.class);
        ResumeTools tools = env.build();
        ResumeRecord record = ownedFailedRecord();
        record.setUserId(99L);
        when(env.resumeRecordMapper.selectById(1L)).thenReturn(record);

        Map<String, Object> result = tools.reanalyzeMyResume(1L, new ToolContext(Map.of("userId", 10L)));

        assertTrue(result.containsKey("error"));
        assertFalse(result.containsKey("success"));
        verifyNoInteractions(env.stringRedisTemplate, env.resumeService);
    }

    private static ResumeRecord ownedFailedRecord() {
        ResumeRecord record = new ResumeRecord();
        record.setId(1L);
        record.setUserId(10L);
        record.setFileName("resume.pdf");
        record.setParseStatus(3);
        return record;
    }

    private static final class AgentToolEnvironment {
        ResumeRecordMapper resumeRecordMapper;
        ResumeService resumeService;
        StringRedisTemplate stringRedisTemplate;

        static AgentToolEnvironment create() {
            return new AgentToolEnvironment();
        }

        ResumeTools build() {
            ResumeTools tools = new ResumeTools();
            ReflectionTestUtils.setField(tools, "resumeRecordMapper", resumeRecordMapper);
            ReflectionTestUtils.setField(tools, "resumeService", resumeService);
            ReflectionTestUtils.setField(tools, "stringRedisTemplate", stringRedisTemplate);
            return tools;
        }
    }
}
