package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.TrainingPlanItem;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

import java.util.List;

/**
 * training_plan_item 明细 Mapper：批量写入、按计划查询。
 *
 * @author lyx-anning
 */
@Mapper
public interface TrainingPlanItemMapper {

    @Insert("""
            <script>
            INSERT INTO training_plan_item (plan_id, day_index, rest, focus,
                    exercise_id, action_name, category, sets, reps, weight_kg,
                    duration_min, notes, sort,
                    is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES
            <foreach collection="items" item="it" separator=",">
                (#{it.planId}, #{it.dayIndex}, #{it.rest}, #{it.focus},
                 #{it.exerciseId}, #{it.actionName}, #{it.category}, #{it.sets}, #{it.reps}, #{it.weightKg},
                 #{it.durationMin}, #{it.notes}, #{it.sort},
                 FALSE, CURRENT_TIMESTAMP, #{it.createdBy}, CURRENT_TIMESTAMP, #{it.updatedBy})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("items") List<TrainingPlanItem> items);

    @Select("""
            SELECT * FROM training_plan_item
            WHERE plan_id = #{planId} AND is_deleted = FALSE
            ORDER BY day_index ASC, sort ASC
            """)
    List<TrainingPlanItem> selectByPlanId(@Param("planId") Long planId);
}
