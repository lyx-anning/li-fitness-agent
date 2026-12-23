package com.seldon.fitnessagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * Token 配额限流配置。对应 application.yml 的 quota.* 。
 *
 * <p>按“每用户每日累计 token 用量”控制 LLM 成本，用量存 PostgreSQL 计数表，跨天自然重置。
 *
 * @author lyx-anning
 */
@Data
@Component
@ConfigurationProperties(prefix = "quota")
public class QuotaProperties {

    /** 总开关。false 时不做配额校验与计数。 */
    private boolean enabled = true;

    /** 每用户每日 token 上限（prompt + completion 合计）。 */
    private long dailyTokenLimit = 200000L;
}
