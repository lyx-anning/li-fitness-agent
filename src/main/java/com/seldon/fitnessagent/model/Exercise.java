package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * exercise 表实体：训练动作库（标准动作字典）。
 *
 * <p>category / primaryMuscle / equipment / difficulty 存
 * {@link com.seldon.fitnessagent.model.enums} 下枚举的 name() 码值。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class Exercise extends BaseEntity {

    private Long id;

    /** 标准中文名（公共库内唯一） */
    private String name;

    /** 英文名 */
    private String nameEn;

    /** 别名，逗号分隔，模糊匹配用 */
    private String aliases;

    /** 类别：STRENGTH / CARDIO / FLEXIBLE */
    private String category;

    /** 主动肌群 MuscleGroup 码 */
    private String primaryMuscle;

    /** 协同肌群，逗号分隔 */
    private String secondaryMuscles;

    /** 器材 Equipment 码 */
    private String equipment;

    /** 难度：BEGINNER / INTERMEDIATE / ADVANCED */
    private String difficulty;

    /** 禁忌标签，逗号分隔：KNEE / LOWER_BACK / SHOULDER / WRIST / HYPERTENSION */
    private String contraindications;

    /** 示意图 URL（可选） */
    private String imageUrl;

    /** 归属范围：GLOBAL 公共库 / USER 用户自定义 */
    private String scope;

    /** scope=USER 时的归属用户（user_account.id），GLOBAL 为空 */
    private Long userId;

    /** 状态：ACTIVE 可用 / PENDING 待管理员审核 */
    private String status;
}
