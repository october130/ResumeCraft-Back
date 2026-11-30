package com.example.myself_resume_analyzer.common.interceptor;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.example.myself_resume_analyzer.common.annotation.RequireRole;
import com.example.myself_resume_analyzer.common.utils.JwTUtils;
import com.example.myself_resume_analyzer.resume.entity.User;
import com.example.myself_resume_analyzer.resume.entity.UserSession;
import com.example.myself_resume_analyzer.resume.mapper.UserMapper;
import com.example.myself_resume_analyzer.resume.mapper.UserSessionMapper;
import io.jsonwebtoken.Claims;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;

import java.lang.annotation.Annotation;
import java.time.LocalDateTime;
import java.util.Arrays;
import java.util.concurrent.TimeUnit;

@Component
@Slf4j
public class AuthInterceptor implements HandlerInterceptor {

    private static final long ACTIVE_TOUCH_MINUTES = 5;

    @Resource
    private JwTUtils jwTUtils;
    @Resource
    private UserSessionMapper userSessionMapper;
    @Resource
    private UserMapper userMapper;
    @Resource
    private RedisTemplate redisTemplate;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) throws Exception {
        String authorization = request.getHeader("Authorization");
        if (authorization == null || !authorization.startsWith("Bearer ")) {
            return sendJson(response, 401, 401, "未登录或token已过期");
        }

        String token = authorization.substring(7);
        Long userId;
        String sessionId;
        String tokenDeviceId;
        try {
            Claims claims = jwTUtils.parseToken(token);
            userId = Long.parseLong(claims.getSubject());
            sessionId = claims.get("sid", String.class);
            tokenDeviceId = claims.get("deviceId", String.class);
        } catch (Exception e) {
            log.warn("JWT 解析失败, URI={}", request.getRequestURI());
            return sendJson(response, 401, 401, "token无效或已过期");
        }

        if (sessionId == null || sessionId.isBlank()) {
            return sendJson(response, 401, 401, "token缺少会话信息");
        }

        UserSession session = userSessionMapper.selectOne(
                new QueryWrapper<UserSession>().eq("session_id", sessionId)
        );
        if (session == null || session.getStatus() == null || session.getStatus() != 1) {
            return sendJson(response, 401, 401, "会话已失效，请重新登录");
        }
        if (session.getUserId() == null || !session.getUserId().equals(userId)) {
            return sendJson(response, 401, 401, "会话与用户不匹配");
        }
        if (session.getExpireTime() == null || session.getExpireTime().isBefore(LocalDateTime.now())) {
            return sendJson(response, 401, 401, "会话已过期，请重新登录");
        }
        if (tokenDeviceId == null || !tokenDeviceId.equals(session.getDeviceId())) {
            return sendJson(response, 401, 401, "设备不一致，请重新登录");
        }

        // 请求头有设备 ID 时也比对；没有时（如 Swagger）依赖 token 里的 deviceId
        String requestDeviceId = request.getHeader("X-Device-Id");
        if (requestDeviceId != null && !requestDeviceId.isBlank()
                && !requestDeviceId.equals(session.getDeviceId())) {
            return sendJson(response, 401, 401, "设备不一致，请重新登录");
        }

        RequireRole requireRole = resolveAnnotation(handler, RequireRole.class);
        if (requireRole != null) {
            User user = userMapper.selectById(userId);
            if (user == null || user.getStatus() == null || user.getStatus() == 0) {
                return sendJson(response, 403, 403, "账号已被禁用");
            }
            boolean allowed = Arrays.stream(requireRole.value())
                    .anyMatch(role -> role.equalsIgnoreCase(user.getRole()));
            if (!allowed) {
                return sendJson(response, 403, 403, "无权限");
            }
            request.setAttribute("role", user.getRole());
        }

        touchSession(session);

        request.setAttribute("userId", userId);
        request.setAttribute("sessionId", sessionId);
        return true;
    }

    /**
     * 每 5 分钟最多更新一次 last_active_time，避免每个请求都写库。
     */
    private void touchSession(UserSession session) {
        try {
            String key = "auth:session:touch:" + session.getSessionId();
            Boolean first = redisTemplate.opsForValue()
                    .setIfAbsent(key, "1", ACTIVE_TOUCH_MINUTES, TimeUnit.MINUTES);
            if (Boolean.TRUE.equals(first)) {
                // 只更新 last_active_time，避免把并发的 status=0 覆盖回 1
                userSessionMapper.update(null,
                        new UpdateWrapper<UserSession>()
                                .set("last_active_time", LocalDateTime.now())
                                .eq("session_id", session.getSessionId())
                                .eq("status", 1));
            }
        } catch (Exception e) {
            log.warn("更新会话活跃时间失败, sessionId={}", session.getSessionId(), e);
        }
    }

    private <A extends Annotation> A resolveAnnotation(Object handler, Class<A> annotationType) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return null;
        }
        A methodAnnotation = handlerMethod.getMethodAnnotation(annotationType);
        if (methodAnnotation != null) {
            return methodAnnotation;
        }
        return handlerMethod.getBeanType().getAnnotation(annotationType);
    }

    private boolean sendJson(HttpServletResponse response, int httpStatus, int code, String message) throws Exception {
        response.setContentType("application/json;charset=utf-8");
        response.setStatus(httpStatus);
        response.getWriter().write("{\"code\":" + code + ",\"message\":\"" + message + "\",\"data\":null}");
        return false;
    }
}
