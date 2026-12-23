package com.seldon.fitnessagent.config;

import lombok.Data;
import lombok.EqualsAndHashCode;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 接口 QPS 限流配置（Bucket4j 进程内令牌桶）。对应 application.yml 的 ratelimit.* 。
 *
 * <p>两类维度：登录用户按 userId 限流；未登录接口（登录/注册）按来源 IP 防爆破。
 *
 * @author lyx-anning
 */
@Data
@Component
@ConfigurationProperties(prefix = "ratelimit")
public class RateLimitProperties {

    /** 总开关。false 时拦截器直接放行（便于本地/压测关闭）。 */
    private boolean enabled = true;

    /** 已登录用户的限流参数。 */
    private Limit user = new Limit(30, 10, 1);

    /** 未登录接口按 IP 的限流参数。 */
    private IpLimit ip = new IpLimit(true, 10, 2, 1);

    /** 令牌桶通用参数。 */
    @Data
    public static class Limit {
        /** 桶容量（突发上限）。 */
        private long capacity;
        /** 每个周期补充的令牌数。 */
        private long refillTokens;
        /** 补充周期（秒）。refillTokens / refillSeconds ≈ 平均每秒请求数。 */
        private long refillSeconds;

        public Limit() {
        }

        public Limit(long capacity, long refillTokens, long refillSeconds) {
            this.capacity = capacity;
            this.refillTokens = refillTokens;
            this.refillSeconds = refillSeconds;
        }
    }

    /** IP 维度额外带独立开关。 */
    @Data
    @EqualsAndHashCode(callSuper = true)
    public static class IpLimit extends Limit {
        /** 是否启用 IP 限流。 */
        private boolean enabled = true;

        public IpLimit() {
        }

        public IpLimit(boolean enabled, long capacity, long refillTokens, long refillSeconds) {
            super(capacity, refillTokens, refillSeconds);
            this.enabled = enabled;
        }
    }
}
