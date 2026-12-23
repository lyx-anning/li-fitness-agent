package com.seldon.fitnessagent.model;

import lombok.Data;

import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * user_token_usage 表实体：某用户某日某模型的 LLM token 累计用量，用于每日配额限流与成本分账。
 *
 * @author lyx-anning
 */
@Data
public class UserTokenUsage {

    private Long id;

    /** 关联 user_account.id */
    private Long userId;

    /** 用量所属日期 */
    private LocalDate usageDate;

    /** 产生本次调用的模型名；迁移前的历史行为 unknown */
    private String model;

    /** 当日该模型累计 token（prompt + completion），配额判定看这一列 */
    private Long tokensUsed;

    /** 输入 token 累计；null 表示该行没有分粒度数据（历史行），不等于 0 */
    private Long inputTokens;

    /** 输出 token 累计；null 语义同 inputTokens */
    private Long outputTokens;

    /** 当日该模型请求次数 */
    private Integer requestCount;

    private LocalDateTime createdAt;

    private LocalDateTime updatedAt;
}
