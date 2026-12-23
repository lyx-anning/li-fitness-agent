package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * plan_execution 表实体：训练计划打卡，组级粒度（一个动作一天 N 组即 N 行）。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PlanExecution extends BaseEntity {

    private Long id;

    /** 关联 training_plan.id */
    private Long planId;

    /** 冗余归属用户 user_account.id */
    private Long userId;

    /** 打卡日期 */
    private LocalDate execDate;

    /** 周内第几天 1-7（服务端由 plan_item 派生，调用方不传） */
    private Integer dayIndex;

    /** 关联 training_plan_item.id */
    private Long planItemId;

    /** 冗余自动作库 */
    private Long exerciseId;

    /** 冗余展示名 */
    private String actionName;

    /** 冗余类别：STRENGTH/CARDIO/FLEXIBLE */
    private String category;

    /** 第几组，1 起 */
    private Integer setNo;

    /** 该组是否完成 */
    private Boolean completed;

    /** 实际完成次数（数值） */
    private Integer reps;

    /** 实际重量 kg */
    private BigDecimal weightKg;

    /** 有氧/计时组时长（分钟） */
    private Integer durationMin;

    private String notes;
}
