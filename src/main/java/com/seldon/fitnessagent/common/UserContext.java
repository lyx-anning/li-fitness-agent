package com.seldon.fitnessagent.common;

/**
 * 当前请求线程的登录用户上下文。
 *
 * <p>由 {@code AuthInterceptor} 在 preHandle 写入、afterCompletion 清理。
 * <p>注意虚拟线程/异步场景下 ThreadLocal 不跨线程传播，需在进入异步逻辑前读取。
 *
 * @author lyx-anning
 */
public final class UserContext {

    private static final ThreadLocal<LoginUser> HOLDER = new ThreadLocal<>();

    private UserContext() {
    }

    public static void set(LoginUser user) {
        HOLDER.set(user);
    }

    public static LoginUser get() {
        return HOLDER.get();
    }

    /** 当前登录用户 id，未登录返回 null。 */
    public static Long userId() {
        LoginUser user = HOLDER.get();
        return user == null ? null : user.userId();
    }

    public static void clear() {
        HOLDER.remove();
    }
}
