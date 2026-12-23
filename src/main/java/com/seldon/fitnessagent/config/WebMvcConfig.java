package com.seldon.fitnessagent.config;

import com.seldon.fitnessagent.config.interceptor.AdminInterceptor;
import com.seldon.fitnessagent.config.interceptor.AuthInterceptor;
import com.seldon.fitnessagent.config.interceptor.RateLimitInterceptor;
import lombok.RequiredArgsConstructor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC 配置：注册鉴权拦截器及其保护/放行路径。
 *
 * <p>路径不含 context-path(/api)。仅显式保护列出的路径，其余（登录、注册、健康检查、Knife4j 文档等）默认不拦截。
 *
 * @author lyx-anning
 */
@Configuration
@RequiredArgsConstructor
public class WebMvcConfig implements WebMvcConfigurer {

    private final AuthInterceptor authInterceptor;
    private final AdminInterceptor adminInterceptor;
    private final RateLimitInterceptor rateLimitInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // 第一层：登录校验——所有受保护路径必须带有效 Bearer Token
        registry.addInterceptor(authInterceptor)
                .addPathPatterns("/ai/**", "/user/**", "/rag/**", "/conversation/**", "/plan/**", "/exercise/**")
                .excludePathPatterns("/auth/register", "/auth/login", "/auth/wechat/login")
                .order(1);

        // 第二层：角色校验——管理端路径额外要求 ADMIN
        registry.addInterceptor(adminInterceptor)
                .addPathPatterns("/rag/**")
                .order(2);

        // 第三层：QPS 限流——登录接口按 userId，/auth/** 无登录态自动回退按 IP 防爆破
        registry.addInterceptor(rateLimitInterceptor)
                .addPathPatterns("/ai/**", "/user/**", "/conversation/**", "/auth/**", "/plan/**", "/exercise/**")
                .order(3);
    }
}
