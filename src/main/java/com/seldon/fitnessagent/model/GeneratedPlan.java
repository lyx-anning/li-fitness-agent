package com.seldon.fitnessagent.model;

import java.math.BigDecimal;
import java.util.List;

/**
 * 大模型结构化输出契约：交给 BeanOutputConverter 生成 JSON Schema 并反序列化。
 *
 * <p>注意：动作只允许给 exerciseId（必须来自候选集），名称/类别由服务端从动作库回填，
 * 模型无权杜撰动作名。
 *
 * @author lyx-anning
 */
public record GeneratedPlan(
        String title,
        String summary,
        List<PlanDay> days
) {

    /** 周内一天；rest=true 时 items 应为空 */
    public record PlanDay(
            Integer dayIndex,
            Boolean rest,
            String focus,
            List<PlanItem> items
    ) {
    }

    /** 当日一个动作 */
    public record PlanItem(
            Long exerciseId,
            Integer sets,
            String reps,
            BigDecimal weightKg,
            Integer durationMin,
            String notes
    ) {
    }
}
