package com.seldon.fitnessagent.config.interceptor;

import com.seldon.fitnessagent.config.JwtProperties;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.common.LoginUser;
import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.service.JwtService;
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
 * JWT 鉴权拦截器：校验受保护路由的 Bearer 令牌，通过后写入 {@link UserContext}。
 *
 * @author lyx-anning
 */
@Component
@RequiredArgsConstructor
public class AuthInterceptor implements HandlerInterceptor {

    private static final String HEADER = "Authorization";
    private static final String PREFIX = "Bearer ";

    private final JwtService jwtService;
    private final ObjectMapper objectMapper;
    private final JwtProperties jwtProperties;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        // CORS 预检直接放行
        if (HttpMethod.OPTIONS.matches(request.getMethod())) {
            return true;
        }
        // 本地测试：鉴权关闭时直接注入默认用户，免去每次携带 token
        if (!jwtProperties.isEnabled()) {
            UserContext.set(new LoginUser(
                    jwtProperties.getDefaultUserId(),
                    jwtProperties.getDefaultUsername(),
                    jwtProperties.getDefaultRole()));
            return true;
        }
        String header = request.getHeader(HEADER);
        if (!StringUtils.hasText(header) || !header.startsWith(PREFIX)) {
            writeUnauthorized(response, ErrorCode.TOKEN_MISSING);
            return false;
        }
        String token = header.substring(PREFIX.length()).trim();
        try {
            LoginUser user = jwtService.parse(token);
            UserContext.set(user);
            return true;
        }
        catch (BizException e) {
            writeUnauthorized(response, ErrorCode.TOKEN_INVALID);
            return false;
        }
    }

    @Override
    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex) {
        // 线程复用（容器线程池），必须清理，避免用户信息串号
        UserContext.clear();
    }

    private void writeUnauthorized(HttpServletResponse response, ErrorCode errorCode) throws IOException {
        response.setStatus(errorCode.getCode());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(objectMapper.writeValueAsString(Result.fail(errorCode)));
    }
}
