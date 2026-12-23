package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * user_daily_health_record 表实体：用户每日健康数据打卡，与 user_account 1:N。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserDailyHealthRecord extends BaseEntity {

    private Long id;

    /** 关联 user_account.id */
    private Long userId;

    /** 记录日期 */
    private LocalDate recordDate;

    /** 当日体重 */
    private BigDecimal weightKg;

    /** 体脂率（%） */
    private BigDecimal bodyFatPercent;

    /** 静息心率（次/分） */
    private Integer restingHr;

    /** 当日训练时长（分钟，手动记录；“是否训练”见派生字段 trainingDone） */
    private Integer trainingMinutes;

    /** 当日运动消耗热量 */
    private Integer exerciseCalories;

    /** 当日摄入热量 */
    private Integer intakeCalories;

    /** 蛋白质（克） */
    private BigDecimal proteinG;

    /** 碳水（克） */
    private BigDecimal carbsG;

    /** 脂肪（克） */
    private BigDecimal fatG;

    /** 饮水量（毫升） */
    private Integer waterMl;

    /** 睡眠时长（小时） */
    private BigDecimal sleepHours;

    /** 步数 */
    private Integer steps;

    /** 当日是否完成训练：已废弃手填，查询时由 plan_execution 派生覆盖，写入路径不碰此字段 */
    private Boolean trainingDone;

    /** 备注 */
    private String note;
}
