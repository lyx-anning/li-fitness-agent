package com.seldon.fitnessagent.model.enums;

/**
 * 动作类别字典：力量 / 有氧 / 柔韧。对应 exercise.category 列。
 *
 * @author lyx-anning
 */
public enum ExerciseCategory {

    STRENGTH("力量"),
    CARDIO("有氧"),
    FLEXIBLE("柔韧");

    private final String label;

    ExerciseCategory(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    public static ExerciseCategory from(String code) {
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
