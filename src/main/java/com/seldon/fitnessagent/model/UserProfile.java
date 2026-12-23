package com.seldon.fitnessagent.model;

import lombok.Data;
import lombok.EqualsAndHashCode;

import java.math.BigDecimal;
import java.time.LocalDate;

/**
 * user_profile 表实体：用户身体基础档案，与 user_account 1:1。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserProfile extends BaseEntity {

    private Long id;

    /** 关联 user_account.id */
    private Long userId;

    /** 0未知 / 1男 / 2女 */
    private Integer gender;

    private LocalDate birthday;

    private BigDecimal heightCm;

    /** 初始体重 */
    private BigDecimal initialWeightKg;

    /** 当前体重（冗余缓存） */
    private BigDecimal currentWeightKg;

    /** 目标体重 */
    private BigDecimal targetWeightKg;

    /** 健身目标：增肌 / 减脂 / 塑形 */
    private String fitnessGoal;

    /** 训练经验：新手 / 中级 / 高级 */
    private String trainingExperience;

    /** 每周可训练频次 */
    private Integer weeklyTrainingDays;

    /** 是否有伤病 */
    private Boolean hasInjury;

    /** 伤病部位/描述 */
    private String injuryDesc;

    /** 饮食禁忌/偏好 */
    private String dietaryRestrictions;
}
