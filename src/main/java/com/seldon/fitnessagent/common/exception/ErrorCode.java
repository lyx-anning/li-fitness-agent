package com.seldon.fitnessagent.common.exception;

import lombok.Getter;

/**
 * 统一业务错误码。code 复用 HTTP 语义状态，便于全局异常处理直接映射响应状态。
 *
 * @author lyx-anning
 */
@Getter
public enum ErrorCode {

    SUCCESS(200, "成功"),
    BAD_REQUEST(400, "请求参数错误"),
    UNAUTHORIZED(401, "未认证或登录已失效"),
    FORBIDDEN(403, "无访问权限"),
    NOT_FOUND(404, "资源不存在"),
    CONFLICT(409, "资源冲突"),
    TOO_MANY_REQUESTS(429, "请求过于频繁，请稍后再试"),
    INTERNAL_ERROR(500, "服务器内部错误"),

    // 限流与配额
    RATE_LIMITED(429, "请求过于频繁，请稍后再试"),
    QUOTA_EXCEEDED(429, "今日用量已达上限，请明天再试或联系管理员提升配额"),

    // 认证相关
    LOGIN_FAILED(401, "用户名或密码错误"),
    CAPTCHA_REQUIRED(428, "登录失败次数过多，请输入验证码后重试"),
    CAPTCHA_INVALID(400, "验证码错误或已失效，请刷新后重试"),
    USERNAME_EXISTS(409, "用户名已存在"),
    TOKEN_MISSING(401, "缺少访问令牌"),
    TOKEN_INVALID(401, "访问令牌无效或已过期");

    private final int code;
    private final String message;

    ErrorCode(int code, String message) {
        this.code = code;
        this.message = message;
    }
}
