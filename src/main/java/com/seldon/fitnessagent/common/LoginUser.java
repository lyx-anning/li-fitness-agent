package com.seldon.fitnessagent.common;

/**
 * 当前登录用户（从 JWT 解析而来）。
 *
 * @param userId   用户 id（user_account.id）
 * @param username 账号名，微信用户可空
 * @param role     角色：USER / ADMIN
 * @author lyx-anning
 */
public record LoginUser(Long userId, String username, String role) {
}
