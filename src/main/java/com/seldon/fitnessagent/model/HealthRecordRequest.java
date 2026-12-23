package com.seldon.fitnessagent.model;

import io.swagger.v3.oas.annotations.media.Schema;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * 每日健康打卡入参：同日重复提交 = 非空字段合并更新（未传字段保留旧值）。
 *
 * <p>trainingDone 不在入参中——"当日是否训练"由 plan_execution 派生，只读。
 *
 * @author lyx-anning
 */
@Schema(description = "每日健康打卡请求")
public record HealthRecordRequest(
        @Schema(description = "记录日期，空=今天；不可未来") LocalDate recordDate,
        @Schema(description = "体重 kg（20-500）") BigDecimal weightKg,
        @Schema(description = "体脂率 %（1-70）") BigDecimal bodyFatPercent,
        @Schema(description = "静息心率 次/分（20-250）") Integer restingHr,
        @Schema(description = "当日训练时长 分钟（0-1440）") Integer trainingMinutes,
        @Schema(description = "睡眠时长 小时（0-24）") BigDecimal sleepHours,
        @Schema(description = "运动消耗 kcal（0-20000）") Integer exerciseCalories,
        @Schema(description = "摄入热量 kcal（0-20000）") Integer intakeCalories,
        @Schema(description = "饮水量 ml（0-20000）") Integer waterMl,
        @Schema(description = "步数（0-200000）") Integer steps,
        @Schema(description = "备注") String note) {
}
