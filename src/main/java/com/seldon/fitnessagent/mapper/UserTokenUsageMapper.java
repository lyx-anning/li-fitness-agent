package com.seldon.fitnessagent.mapper;

import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.time.LocalDate;

/**
 * user_token_usage 的 MyBatis Mapper：按 (user_id, usage_date, model) 累计 token 用量。
 *
 * <p>upsert 基于唯一索引 uk_token_usage_user_date_model，冲突时累加增量。
 *
 * <p>历史注记：该表原本一天只有一行，所以查当日用量用的是 {@code MAX(tokens_used)}；
 * 拆出 model 维度后一天会有多行（对话模型 + 摘要模型各一行），MAX 只能拿到用量最大的
 * 那一行、剩余部分全部漏计，配额会被系统性低估，因此必须用 SUM。
 *
 * @author lyx-anning
 */
@Mapper
public interface UserTokenUsageMapper {

    /**
     * 查询某用户某日已用 token（一切模型的总量，配额判定用）；
     * 无 GROUP BY 的聚合保证零行输入也返回单行，无记录时得 0（跨天首次请求不炸）。
     */
    @Select("""
            SELECT COALESCE(SUM(tokens_used), 0) FROM user_token_usage
            WHERE user_id = #{userId} AND usage_date = #{usageDate}
            """)
    long selectTokensUsed(@Param("userId") Long userId, @Param("usageDate") LocalDate usageDate);

    /**
     * 累加当日某模型的 token 用量与请求次数；当日该模型首次插入，已存在则增量更新。
     *
     * <p>inputTokens/outputTokens 允许 null：模型未回报分粒度时不能伪造成 0，否则成本查询
     * 会把它们当成“免费”。jdbcType 必须写：参数为 null 时 pgjdbc 传未指定类型，显式声明更稳。
     * 累加时只在本次真拿到分项才写入，本次为 null 则保留原值，避免把“未统计”洗成 0；
     * 原值是历史 NULL 行时以 0 为起点，不会把新数据写没。
     */
    @Insert("""
            INSERT INTO user_token_usage
                (user_id, usage_date, model, tokens_used, input_tokens, output_tokens, request_count, created_at, updated_at)
            VALUES (#{userId}, #{usageDate}, #{model}, #{tokens},
                    #{inputTokens,jdbcType=BIGINT}, #{outputTokens,jdbcType=BIGINT}, 1, CURRENT_TIMESTAMP, CURRENT_TIMESTAMP)
            ON CONFLICT (user_id, usage_date, model) DO UPDATE SET
                tokens_used   = user_token_usage.tokens_used + EXCLUDED.tokens_used,
                input_tokens  = CASE WHEN EXCLUDED.input_tokens IS NULL THEN user_token_usage.input_tokens
                                     ELSE COALESCE(user_token_usage.input_tokens, 0) + EXCLUDED.input_tokens END,
                output_tokens = CASE WHEN EXCLUDED.output_tokens IS NULL THEN user_token_usage.output_tokens
                                     ELSE COALESCE(user_token_usage.output_tokens, 0) + EXCLUDED.output_tokens END,
                request_count = user_token_usage.request_count + 1,
                updated_at    = CURRENT_TIMESTAMP
            """)
    int addUsage(@Param("userId") Long userId,
                 @Param("usageDate") LocalDate usageDate,
                 @Param("model") String model,
                 @Param("tokens") long tokens,
                 @Param("inputTokens") Long inputTokens,
                 @Param("outputTokens") Long outputTokens);
}
