package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.UserAccount;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * user_account 的 MyBatis Mapper。
 *
 * <p>SQL 使用 PostgreSQL 语法；查询一律过滤 is_deleted = FALSE，
 * 删除采用软删除（UPDATE is_deleted = TRUE）。
 *
 * @author lyx-anning
 */
@Mapper
public interface UserAccountMapper {

    @Insert("""
            INSERT INTO user_account (username, password_hash, wechat_openid, wechat_unionid, role,
                                      is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES (#{username}, #{passwordHash}, #{wechatOpenid}, #{wechatUnionid}, #{role},
                    FALSE, CURRENT_TIMESTAMP, #{createdBy}, CURRENT_TIMESTAMP, #{updatedBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(UserAccount account);

    @Select("""
            SELECT id, username, password_hash AS passwordHash,
                   wechat_openid AS wechatOpenid, wechat_unionid AS wechatUnionid, role,
                   is_deleted AS isDeleted, created_at AS createdAt, created_by AS createdBy,
                   updated_at AS updatedAt, updated_by AS updatedBy
            FROM user_account
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    UserAccount selectById(@Param("id") Long id);

    @Select("""
            SELECT id, username, password_hash AS passwordHash,
                   wechat_openid AS wechatOpenid, wechat_unionid AS wechatUnionid, role,
                   is_deleted AS isDeleted, created_at AS createdAt, created_by AS createdBy,
                   updated_at AS updatedAt, updated_by AS updatedBy
            FROM user_account
            WHERE username = #{username} AND is_deleted = FALSE
            """)
    UserAccount selectByUsername(@Param("username") String username);

    @Select("""
            SELECT id, username, password_hash AS passwordHash,
                   wechat_openid AS wechatOpenid, wechat_unionid AS wechatUnionid, role,
                   is_deleted AS isDeleted, created_at AS createdAt, created_by AS createdBy,
                   updated_at AS updatedAt, updated_by AS updatedBy
            FROM user_account
            WHERE wechat_openid = #{openid} AND is_deleted = FALSE
            """)
    UserAccount selectByWechatOpenid(@Param("openid") String openid);

    @Update("""
            UPDATE user_account
            SET password_hash = #{passwordHash}, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    int updatePasswordHash(@Param("id") Long id,
                           @Param("passwordHash") String passwordHash,
                           @Param("operatorId") Long operatorId);

    @Update("""
            UPDATE user_account
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    int softDelete(@Param("id") Long id, @Param("operatorId") Long operatorId);
}
