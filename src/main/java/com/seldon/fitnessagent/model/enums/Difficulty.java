package com.seldon.fitnessagent.model.enums;

/**
 * 动作难度字典。对应 exercise.difficulty 列；
 * 新用户生成计划时建议限定 BEGINNER 候选。
 *
 * @author lyx-anning
 */
public enum Difficulty {

    BEGINNER("入门"),
    INTERMEDIATE("进阶"),
    ADVANCED("高阶");

    private final String label;

    Difficulty(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static Difficulty from(String code) {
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
