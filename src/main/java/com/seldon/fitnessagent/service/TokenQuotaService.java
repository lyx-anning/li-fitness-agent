package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.config.QuotaProperties;
import com.seldon.fitnessagent.mapper.UserTokenUsageMapper;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDate;

/**
 * Token 每日配额服务：调用前查当日已用量是否超限，调用后累加用量到 PostgreSQL 计数表。
 *
 * @author lyx-anning
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TokenQuotaService {

    /** 模型名取不到时的占位值，与迁移 SQL 里历史行的 DEFAULT 保持一致，便于查询时整体排除。 */
    public static final String MODEL_UNKNOWN = "unknown";

    private final QuotaProperties properties;
    private final UserTokenUsageMapper tokenUsageMapper;

    /** 配额未超则放行，否则抛 {@link ErrorCode#QUOTA_EXCEEDED}。未启用或无用户身份直接放行。 */
    public void checkOrThrow(Long userId) {
        if (!properties.isEnabled() || userId == null) {
            return;
        }
        long used = tokenUsageMapper.selectTokensUsed(userId, LocalDate.now());
        if (used >= properties.getDailyTokenLimit()) {
            log.warn("用户 {} 今日 token 用量 {}/{} 已达上限", userId, used, properties.getDailyTokenLimit());
            throw new BizException(ErrorCode.QUOTA_EXCEEDED);
        }
    }

    /** 累加本次请求消耗；写库失败仅告警，不影响已完成的对话。 */
    public void record(Long userId, UsageDetail detail) {
        if (!properties.isEnabled() || userId == null || detail == null || detail.total() <= 0) {
            return;
        }
        try {
            tokenUsageMapper.addUsage(userId, LocalDate.now(), detail.model(),
                    detail.total(), detail.inputTokens(), detail.outputTokens());
        } catch (Exception e) {
            log.warn("记录用户 {} token 用量失败: {}", userId, e.getMessage());
        }
    }

    /**
     * 单次调用的用量快照。
     *
     * <p>{@code inputTokens}/{@code outputTokens} 用包装类型是为了保留“模型没报”这一信息：
     * 成本换算需要输入/输出分别计价（qwen-plus 0.8 元 / 2 元每百万），写 0 会把真实消耗算成免费。
     *
     * @param model        模型名，永不为 null（取不到时为 {@link #MODEL_UNKNOWN}）
     * @param total        总 token，小于等于 0 时上游直接丢弃该次记账
     * @param inputTokens  输入 token，null 表示未上报
     * @param outputTokens 输出 token，null 表示未上报
     */
    public record UsageDetail(String model, long total, Long inputTokens, Long outputTokens) {
    }
}
