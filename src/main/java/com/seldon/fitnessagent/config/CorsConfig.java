package com.seldon.fitnessagent.config;

/**
 * @author lyx-anning
 * @title: CorsConfig
 * @date 2026/10/1614:12
 */

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * 全局跨域配置。
 * <p>允许来源改为配置化白名单（逗号分隔）：开发默认 {@code *} 方便联调；
 * 生产在 application-prod.yml 收紧为实际域名（同源部署时基本用不到 CORS）。</p>
 */
@Configuration
public class CorsConfig implements WebMvcConfigurer {

  @Value("${cors.allowed-origin-patterns:*}")
  private String allowedOriginPatterns;

  @Override
  public void addCorsMappings(CorsRegistry registry) {
    // 覆盖所有请求
    registry.addMapping("/**")
            // 允许发送 Cookie
            .allowCredentials(true)
            // 放行哪些域名（必须用 patterns，否则 * 会和 allowCredentials 冲突）
            .allowedOriginPatterns(allowedOriginPatterns.split(","))
            .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
            .allowedHeaders("*")
            .exposedHeaders("Authorization");
  }
}
