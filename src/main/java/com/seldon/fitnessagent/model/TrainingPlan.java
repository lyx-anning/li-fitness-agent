package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * training_plan 表实体：用户训练计划（周模板，weeks 为重复周数）。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class TrainingPlan extends BaseEntity {

    private Long id;

    /** 归属用户 user_account.id */
    private Long userId;

    private String title;

    /** 目标码：CUT / BULK / RECOMP */
    private String goal;

    /** 计划重复周数 */
    private Integer weeks;

    /** 每周训练+休息排布天数（7） */
    private Integer daysPerWeek;

    /** 生成时限定的器材码，逗号分隔 */
    private String equipment;

    /** 总体说明/进阶提示 */
    private String summary;

    /** GENERATED 接口生成 / CHAT 对话保存 */
    private String source;

    /** source=CHAT 时溯源会话 */
    private String conversationId;

    /** ACTIVE / PAUSED / DONE */
    private String status;
}
