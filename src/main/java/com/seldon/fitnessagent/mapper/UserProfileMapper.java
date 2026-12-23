package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.UserProfile;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/**
 * user_profile 的 MyBatis Mapper。
 *
 * <p>依赖 mybatis map-underscore-to-camel-case=true 完成列名到驼峰字段的映射。
 * <p>查询过滤 is_deleted = FALSE，删除采用软删除。
 *
 * @author lyx-anning
 */
@Mapper
public interface UserProfileMapper {

    @Insert("""
            INSERT INTO user_profile (user_id, gender, birthday, height_cm,
                                      initial_weight_kg, current_weight_kg, target_weight_kg,
                                      fitness_goal, training_experience, weekly_training_days,
                                      has_injury, injury_desc, dietary_restrictions,
                                      is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES (#{userId}, #{gender}, #{birthday}, #{heightCm},
                    /* 初始体重是一次性锚点：没显式传则取本次当前体重，与 updateByUserId 同语义。
                       ::NUMERIC 必须写：两个参数全为 null 时 PostgreSQL 推断不出 COALESCE 结果类型，
                       实测报 could not determine data type of parameter；jdbcType 只兼容 pgjdbc 一条路径 */
                    COALESCE(#{initialWeightKg,jdbcType=NUMERIC}::NUMERIC, #{currentWeightKg,jdbcType=NUMERIC}::NUMERIC),
                    #{currentWeightKg}, #{targetWeightKg},
                    #{fitnessGoal}, #{trainingExperience}, #{weeklyTrainingDays},
                    #{hasInjury}, #{injuryDesc}, #{dietaryRestrictions},
                    FALSE, CURRENT_TIMESTAMP, #{createdBy}, CURRENT_TIMESTAMP, #{updatedBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(UserProfile profile);

    @Select("""
            SELECT * FROM user_profile
            WHERE user_id = #{userId} AND is_deleted = FALSE
            """)
    UserProfile selectByUserId(@Param("userId") Long userId);

    /**
     * 动态更新：只更新非空字段。
     *
     * <p>initial_weight_kg 例外，不能用 {@code <if>} 包：它语义上是“开始健身时的体重”，
     * 属于一次性基准，需要在本行内自己判断“该不该写”，而不是看调用方传没传：
     * <ul>
     *   <li>显式传了 initialWeightKg → 覆盖（用户在档案页手填、或自述“我一开始 80kg”，允许纠正）；</li>
     *   <li>没传 → 仅在库中为空时用本次 currentWeightKg 锚定，已有值永不被当前体重顶掉。</li>
     * </ul>
     * 这样建档工具、健康打卡同步（只传 currentWeightKg）等多条入口都不必各自写判空逻辑。
     * 两个参数必须带 jdbcType=NUMERIC：去掉 {@code <if>} 后它们会以 null 进入预编译语句，
     * 不声明类型 MyBatis 按 JdbcType.OTHER 传，PostgreSQL 报“无法确定参数类型”。
     */
    @Update("""
            <script>
            UPDATE user_profile
            <set>
                <if test="gender != null">gender = #{gender},</if>
                <if test="birthday != null">birthday = #{birthday},</if>
                <if test="heightCm != null">height_cm = #{heightCm},</if>
                /* 优先级：显式传入 > 库中已有值 > 本次当前体重（即“首次锚定，之后只能显式纠正”） */
                initial_weight_kg = COALESCE(#{initialWeightKg,jdbcType=NUMERIC}::NUMERIC,
                                             initial_weight_kg,
                                             #{currentWeightKg,jdbcType=NUMERIC}::NUMERIC),
                <if test="currentWeightKg != null">current_weight_kg = #{currentWeightKg},</if>
                <if test="targetWeightKg != null">target_weight_kg = #{targetWeightKg},</if>
                <if test="fitnessGoal != null">fitness_goal = #{fitnessGoal},</if>
                <if test="trainingExperience != null">training_experience = #{trainingExperience},</if>
                <if test="weeklyTrainingDays != null">weekly_training_days = #{weeklyTrainingDays},</if>
                <if test="hasInjury != null">has_injury = #{hasInjury},</if>
                <if test="injuryDesc != null">injury_desc = #{injuryDesc},</if>
                <if test="dietaryRestrictions != null">dietary_restrictions = #{dietaryRestrictions},</if>
                updated_at = CURRENT_TIMESTAMP,
                updated_by = #{updatedBy}
            </set>
            WHERE user_id = #{userId} AND is_deleted = FALSE
            </script>
            """)
    int updateByUserId(UserProfile profile);

    @Update("""
            UPDATE user_profile
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE user_id = #{userId} AND is_deleted = FALSE
            """)
    int softDelete(@Param("userId") Long userId, @Param("operatorId") Long operatorId);
}
