package com.seldon.fitnessagent.model.enums;

/**
 * 训练肌群字典（封闭集合，不建表）。
 *
 * <p>对应 exercise.primary_muscle / secondary_muscles 列的取值；
 * 细分部位（如股四头肌）写在动作的说明/别名里，不进枚举。
 *
 * @author lyx-anning
 */
public enum MuscleGroup {

    CHEST("胸"),
    BACK("背"),
    LEGS("腿臀"),
    SHOULDER("肩"),
    ARMS("手臂"),
    CORE("核心"),
    CARDIO("心肺"),
    FLEXIBILITY("柔韧");

    private final String label;

    MuscleGroup(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 安全解析：非法/空值返回 null，不抛异常。 */
    public static MuscleGroup from(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
