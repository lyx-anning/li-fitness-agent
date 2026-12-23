package com.seldon.fitnessagent.config.interceptor;

import com.seldon.fitnessagent.model.enums.UserRole;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.common.LoginUser;
import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import lombok.RequiredArgsConstructor;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.io.IOException;

/**
 * 管理员权限拦截器：在 {@link AuthInterceptor} 之后执行（order=2），
 * 校验当前登录用户 role 为 ADMIN，否则返回 403。
 *
 * <p>仅注册到管理端路径（/rag/**），实现"仅管理员可访问"。
 *
 * @author lyx-anning
 */
@Component
@RequiredArgsConstructor
public class AdminInterceptor implements HandlerInterceptor {


    private final ObjectMapper objectMapper;

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws IOException {
        LoginUser user = UserContext.get();
        if (user == null || !UserRole.isAdmin(user.role())) {
            writeForbidden(response);
            return false;
        }
        return true;
    }

    private void writeForbidden(HttpServletResponse response) throws IOException {
        response.setStatus(ErrorCode.FORBIDDEN.getCode());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding("UTF-8");
        response.getWriter().write(
                objectMapper.writeValueAsString(Result.fail(ErrorCode.FORBIDDEN, "仅管理员可访问此接口"))
        );
    }
}
