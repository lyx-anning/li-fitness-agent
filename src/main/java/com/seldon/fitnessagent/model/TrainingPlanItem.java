package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;

/**
 * training_plan_item 表实体：计划周内明细，一天多行动作；休息日单行 rest=TRUE。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TrainingPlanItem extends BaseEntity {

    private Long id;

    /** 关联 training_plan.id */
    private Long planId;

    /** 周内第几天 1-7 */
    private Integer dayIndex;

    /** 是否休息日 */
    private Boolean rest;

    /** 当日主题，如 推/拉/腿 */
    private String focus;

    /** 引用 exercise.id（可空兼容纯文本动作） */
    private Long exerciseId;

    /** 冗余展示名（取自动作库标准名） */
    private String actionName;

    /** 冗余类别：STRENGTH/CARDIO/FLEXIBLE */
    private String category;

    /** 组数 */
    private Integer sets;

    /** 次数，支持 "8-12"/"力竭" */
    private String reps;

    /** 建议重量（kg），自重类可空 */
    private BigDecimal weightKg;

    /** 有氧时长（分钟） */
    private Integer durationMin;

    private String notes;

    /** 当日内顺序 */
    private Integer sort;
}
