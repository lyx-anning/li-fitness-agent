package com.seldon.fitnessagent.model;

/**
 * POST /plan/{id}/adjust 入参：当日计划调整。
 *
 * @param adjustDate yyyy-MM-dd，默认今天；不可早于计划创建日、须在计划周期内
 * @param mode       LIGHTEN 降容量 / REST 转休息
 * @param days       仅 REST 生效：自 adjustDate 连续顺延天数（1-7），遇模板休息日自动跳过
 * @param reason     可选原因（如"状态差""感冒"），截断 120 字符存储
 * @author lyx-anning
 */
public record PlanAdjustRequest(
        String adjustDate,
        String mode,
        Integer days,
        String reason) {
}
