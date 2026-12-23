package com.seldon.fitnessagent.model;

import com.fasterxml.jackson.annotation.JsonIgnore;
import lombok.Data;
import lombok.EqualsAndHashCode;

/**
 * user_account 表实体：登录鉴权（账号密码 + 微信 OAuth）。
 *
 * <p>username/password_hash 与 wechat_openid 至少存在一种登录方式，由应用层保证。
 *
 * @author lyx-anning
 */
@Data
@EqualsAndHashCode(callSuper = true)
public class UserAccount extends BaseEntity {

    private Long id;

    /** 账号名 */
    private String username;

    /** BCrypt 密码哈希，不存明文 */
    @JsonIgnore
    private String passwordHash;

    /** 微信 openid */
    private String wechatOpenid;

    /** 微信 unionid */
    private String wechatUnionid;

    /** 角色：USER / ADMIN */
    private String role;
}
