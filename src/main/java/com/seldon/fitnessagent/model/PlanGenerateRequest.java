package com.seldon.fitnessagent.model;

import java.util.List;

/**
 * POST /plan/generate 入参：训练计划生成请求。
 *
 * @param goal         目标码 CUT/BULK/RECOMP（或中文，服务内归一）
 * @param weeks        重复周数，默认 4
 * @param daysPerWeek  每周训练天数（不含休息日），默认 3，范围 2-6
 * @param equipment    可用器材码列表（Equipment 枚举名），空 = 不限
 * @param avoid        需规避的禁忌标签（KNEE/LOWER_BACK/SHOULDER/WRIST/HYPERTENSION…），空 = 无
 * @param extraRequest 用户补充要求，如"只有晚上 40 分钟"
 * @author lyx-anning
 */
public record PlanGenerateRequest(
        String goal,
        Integer weeks,
        Integer daysPerWeek,
        List<String> equipment,
        List<String> avoid,
        String extraRequest
) {
}
