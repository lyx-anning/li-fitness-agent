package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.TrainingPlan;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.util.List;

/**
 * training_plan 主表 Mapper。查询一律带 user_id 或先取回校验归属（防越权）。
 *
 * @author lyx-anning
 */
@Mapper
public interface TrainingPlanMapper {

    @Insert("""
            INSERT INTO training_plan (user_id, title, goal, weeks, days_per_week,
                    equipment, summary, source, conversation_id, status,
                    is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES (#{userId}, #{title}, #{goal}, #{weeks}, #{daysPerWeek},
                    #{equipment}, #{summary}, #{source}, #{conversationId}, #{status},
                    FALSE, CURRENT_TIMESTAMP, #{createdBy}, CURRENT_TIMESTAMP, #{updatedBy})
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int insert(TrainingPlan plan);

    @Select("""
            SELECT * FROM training_plan
            WHERE id = #{id} AND user_id = #{userId} AND is_deleted = FALSE
            """)
    TrainingPlan selectByIdAndUser(@Param("id") Long id, @Param("userId") Long userId);

    @Select("""
            SELECT * FROM training_plan
            WHERE user_id = #{userId} AND is_deleted = FALSE
            ORDER BY updated_at DESC
            LIMIT 100
            """)
    List<TrainingPlan> selectByUserId(@Param("userId") Long userId);

    @Update("""
            UPDATE training_plan
            SET status = #{status}, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND user_id = #{operatorId} AND is_deleted = FALSE
            """)
    int updateStatus(@Param("id") Long id,
                     @Param("status") String status,
                     @Param("operatorId") Long operatorId);

    @Update("""
            UPDATE training_plan
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND user_id = #{operatorId} AND is_deleted = FALSE
            """)
    int softDelete(@Param("id") Long id, @Param("operatorId") Long operatorId);
}
