package com.seldon.fitnessagent.model.enums;

/**
 * 所需器材字典。对应 exercise.equipment 列；
 * 生成计划时按用户可用器材过滤候选动作。
 *
 * @author lyx-anning
 */
public enum Equipment {

    BODYWEIGHT("自重"),
    DUMBBELL("哑铃"),
    BARBELL("杠铃"),
    KETTLEBELL("壶铃"),
    MACHINE("器械"),
    CABLE("绳索"),
    BAND("弹力带"),
    OTHER("其他");

    private final String label;

    Equipment(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static Equipment from(String code) {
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
