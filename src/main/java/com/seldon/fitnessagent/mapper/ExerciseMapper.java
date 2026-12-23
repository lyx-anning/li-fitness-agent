package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.Exercise;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * exercise 动作库 Mapper。
 *
 * <p>依赖 map-underscore-to-camel-case 映射；查询过滤 is_deleted = FALSE，删除走软删。
 * <p>{@link #selectCandidates} 为计划生成的受控候选集查询：类别/器材/难度/肌群均可选过滤。
 *
 * @author lyx-anning
 */
@Mapper
public interface ExerciseMapper {

    @Insert("""
            INSERT INTO exercise (name, name_en, aliases, category, primary_muscle,
                    secondary_muscles, equipment, difficulty, contraindications,
                    image_url, scope, user_id, status,
                    is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES (#{name}, #{nameEn}, #{aliases}, #{category}, #{primaryMuscle},
                    #{secondaryMuscles}, #{equipment}, #{difficulty}, #{contraindications},
                    #{imageUrl}, #{scope}, #{userId}, #{status},
                    FALSE, CURRENT_TIMESTAMP, #{createdBy}, CURRENT_TIMESTAMP, #{updatedBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(Exercise exercise);

    @Select("""
            SELECT * FROM exercise
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    Exercise selectById(@Param("id") Long id);

    /** 按标准名精确查（候选集校验/别名回退用） */
    @Select("""
            SELECT * FROM exercise
            WHERE name = #{name} AND is_deleted = FALSE
              AND (scope = 'GLOBAL' OR (scope = 'USER' AND user_id = #{userId}))
            LIMIT 1
            """)
    Exercise selectByName(@Param("name") String name, @Param("userId") Long userId);

    /**
     * 计划生成候选集：公共 ACTIVE + 该用户 ACTIVE 自定义；
     * category / equipmentList / difficultyList / muscleList 为可选 IN 过滤（传 null 不过滤）。
     */
    @Select("""
            <script>
            SELECT * FROM exercise
            WHERE is_deleted = FALSE
              AND status = 'ACTIVE'
              AND (scope = 'GLOBAL' OR (scope = 'USER' AND user_id = #{userId}))
            <if test="category != null">AND category = #{category}</if>
            <if test="equipmentList != null and equipmentList.size() > 0">
                AND equipment IN
                <foreach collection="equipmentList" item="e" open="(" separator="," close=")">#{e}</foreach>
            </if>
            <if test="difficultyList != null and difficultyList.size() > 0">
                AND difficulty IN
                <foreach collection="difficultyList" item="d" open="(" separator="," close=")">#{d}</foreach>
            </if>
            <if test="muscleList != null and muscleList.size() > 0">
                AND primary_muscle IN
                <foreach collection="muscleList" item="m" open="(" separator="," close=")">#{m}</foreach>
            </if>
            ORDER BY primary_muscle, difficulty, name
            </script>
            """)
    List<Exercise> selectCandidates(@Param("userId") Long userId,
                                    @Param("category") String category,
                                    @Param("equipmentList") List<String> equipmentList,
                                    @Param("difficultyList") List<String> difficultyList,
                                    @Param("muscleList") List<String> muscleList);

    /** 管理员审核：PENDING -> ACTIVE / REJECTED 前置的状态流转 */
    @Update("""
            UPDATE exercise
            SET status = #{status}, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    int updateStatus(@Param("id") Long id,
                     @Param("status") String status,
                     @Param("operatorId") Long operatorId);

    @Update("""
            UPDATE exercise
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    int softDelete(@Param("id") Long id, @Param("operatorId") Long operatorId);
}
