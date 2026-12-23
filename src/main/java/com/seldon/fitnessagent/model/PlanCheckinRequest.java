package com.seldon.fitnessagent.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * POST /plan/{id}/checkin 入参：一次提交某天的打卡明细。
 *
 * <p>语义为「按动作项整组替换」：同一 execDate + planItemId 重复提交会覆盖旧记录，
 * 未提交的其它动作项不受影响，支持逐动作增量打卡与事后修改。
 *
 * @param execDate 打卡日期 yyyy-MM-dd，空 = 今天；不允许未来，不允许早于计划创建日
 * @param items    当天打卡的动作项列表
 * @author lyx-anning
 */
public record PlanCheckinRequest(
        String execDate,
        List<ItemEntry> items
) {

    /** 单个计划动作项（training_plan_item.id）的实际完成组明细 */
    public record ItemEntry(
            Long planItemId,
            List<SetEntry> sets
    ) {
    }

    /** 一组：setNo 空则按数组顺序 1 起编号；completed 空视为 true */
    public record SetEntry(
            Integer setNo,
            Boolean completed,
            Integer reps,
            BigDecimal weightKg,
            Integer durationMin,
            String notes
    ) {
    }
}
