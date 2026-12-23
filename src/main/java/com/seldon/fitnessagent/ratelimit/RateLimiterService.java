package com.seldon.fitnessagent.ratelimit;

import com.seldon.fitnessagent.config.RateLimitProperties;
import com.seldon.fitnessagent.config.RateLimitProperties.Limit;
import io.github.bucket4j.Bandwidth;
import io.github.bucket4j.Bucket;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 进程内 QPS 限流服务：基于 Bucket4j 令牌桶，按 key（用户/IP）各维护一个桶。
 *
 * <p>单机部署（无 Redis）下进程内计数即准确；桶存于 {@link ConcurrentHashMap}，
 * 活跃 key 数量有限，符合 2C2G 资源约束。多实例集群时需换分布式计数。
 *
 * @author lyx-anning
 */
@Service
@RequiredArgsConstructor
public class RateLimiterService {

    private final RateLimitProperties properties;

    /** key -> 令牌桶。key 形如 "u:123" / "i:1.2.3.4"。 */
    private final Map<String, Bucket> buckets = new ConcurrentHashMap<>();

    /** 已登录用户是否放行（消耗 1 个令牌）。 */
    public boolean tryAcquireUser(long userId) {
        if (!properties.isEnabled()) {
            return true;
        }
        return acquire("u:" + userId, properties.getUser());
    }

    /** 未登录接口按来源 IP 是否放行。 */
    public boolean tryAcquireIp(String ip) {
        RateLimitProperties.IpLimit ipLimit = properties.getIp();
        if (!properties.isEnabled() || ipLimit == null || !ipLimit.isEnabled()) {
            return true;
        }
        return acquire("i:" + ip, ipLimit);
    }

    private boolean acquire(String key, Limit limit) {
        return buckets.computeIfAbsent(key, k -> newBucket(limit)).tryConsume(1);
    }

    private Bucket newBucket(Limit limit) {
        Bandwidth bandwidth = Bandwidth.builder()
                .capacity(Math.max(1, limit.getCapacity()))
                .refillIntervally(Math.max(1, limit.getRefillTokens()),
                        Duration.ofSeconds(Math.max(1, limit.getRefillSeconds())))
                .build();
        return Bucket.builder().addLimit(bandwidth).build();
    }
}
