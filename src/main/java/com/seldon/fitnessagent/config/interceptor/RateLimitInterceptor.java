package com.seldon.fitnessagent.config.interceptor;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.ratelimit.RateLimiterService;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * QPS 限流拦截器：登录用户按 userId 限流，未登录接口按来源 IP 防爆破，超限返回 429。
 *
 * <p>注册在鉴权之后（order 3），此时 {@link UserContext} 已由 AuthInterceptor 写入。
 *
 * @author lyx-anning
 */
@Component
@RequiredArgsConstructor
public class RateLimitInterceptor implements HandlerInterceptor {

    private final RateLimiterService rateLimiterService;
    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // CORS 预检不计额度
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        Long userId = UserContext.userId();
        boolean allowed;
        if (userId != null) {
            allowed = rateLimiterService.tryAcquireUser(userId);
        } else {
            allowed = rateLimiterService.tryAcquireIp(clientIp(request));
        }
        if (!allowed) {
            writeTooManyRequests(response);
            return false;
        }
        return true;
    }

    /** 优先取反向代理（Nginx）透传的真实 IP。 */
    private static String clientIp(HttpServletRequest request) {
        String xff = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(xff)) {
            int comma = xff.indexOf(',');
            return (comma > 0 ? xff.substring(0, comma) : xff).trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (StringUtils.hasText(realIp)) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    private void writeTooManyRequests(HttpServletResponse response) throws IOException {
        response.setStatus(ErrorCode.RATE_LIMITED.getCode());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(ErrorCode.RATE_LIMITED)));
    }
}
