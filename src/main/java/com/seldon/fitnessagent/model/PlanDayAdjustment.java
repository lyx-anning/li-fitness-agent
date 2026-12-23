package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.time.LocalDate;

/**
 * plan_day_adjustment 表实体：某天的临时调整（LIGHTEN 降容量 / REST 转休息），不动周模板。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class PlanDayAdjustment extends BaseEntity {

    private Long id;

    /** 关联 training_plan.id */
    private Long planId;

    /** 冗余归属用户 user_account.id */
    private Long userId;

    /** 被调整的日期 */
    private LocalDate adjustDate;

    /** 周内第几天 1-7（服务端按 (date-创建日) mod 7 + 1 派生，调用方不传） */
    private Integer dayIndex;

    /** LIGHTEN 降容量 / REST 转休息 */
    private String mode;

    /** 用户填写的原因摘要，可空 */
    private String reason;

    /** LIGHTEN 降级后的明细快照 JSON；REST 为空 */
    private String itemsJson;
}
