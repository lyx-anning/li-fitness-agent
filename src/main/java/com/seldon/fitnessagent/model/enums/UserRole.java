package com.seldon.fitnessagent.model.enums;

/**
 * 用户角色字典：普通用户 / 管理员。对应 user_account.role 列与 JWT role claim。
 * 角色判定一律走本枚举，不允许散落的字符串字面量。
 *
 * @author lyx-anning
 */
public enum UserRole {

    USER("普通用户"),
    ADMIN("管理员");

    private final String label;

    UserRole(String label) {
        this.label = label;
    }

    public String getLabel() {
        return label;
    }

    /** 容错解析：null/空白/非法值返回 null，不抛异常 */
    public static UserRole from(String code) {
        if (code == null || code.isBlank()) {
            return null;
        }
        try {
            return valueOf(code.trim().toUpperCase());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    /** 角色字符串是否管理员：大小写不敏感、null 安全 */
    public static boolean isAdmin(String role) {
        return ADMIN == from(role);
    }
}
