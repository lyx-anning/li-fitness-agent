package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.PlanExecution;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/**
 * plan_execution 打卡 Mapper：组级批量写入、按动作项整组替换、区间回看。
 *
 * <p>查询均带 plan_id（归属已在服务层校验过用户），软删过滤走部分索引。
 *
 * @author lyx-anning
 */
@Mapper
public interface PlanExecutionMapper {

    @Insert("""
            <script>
            INSERT INTO plan_execution (plan_id, user_id, exec_date, day_index,
                    plan_item_id, exercise_id, action_name, category,
                    set_no, completed, reps, weight_kg, duration_min, notes,
                    is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES
            <foreach collection="rows" item="r" separator=",">
                (#{r.planId}, #{r.userId}, #{r.execDate}, #{r.dayIndex},
                 #{r.planItemId}, #{r.exerciseId}, #{r.actionName}, #{r.category},
                 #{r.setNo}, #{r.completed}, #{r.reps}, #{r.weightKg}, #{r.durationMin}, #{r.notes},
                 FALSE, CURRENT_TIMESTAMP, #{r.createdBy}, CURRENT_TIMESTAMP, #{r.updatedBy})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<PlanExecution> rows);

    /** 重打卡覆盖语义：软删该日这些动作项的全部旧组记录 */
    @Update("""
            <script>
            UPDATE plan_execution
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE plan_id = #{planId} AND exec_date = #{execDate} AND is_deleted = FALSE
              AND plan_item_id IN
              <foreach collection="planItemIds" item="pi" open="(" separator="," close=")">#{pi}</foreach>
            </script>
            """)
    int softDeleteByItems(@Param("planId") Long planId,
                          @Param("execDate") LocalDate execDate,
                          @Param("planItemIds") List<Long> planItemIds,
                          @Param("operatorId") Long operatorId);

    @Select("""
            SELECT * FROM plan_execution
            WHERE plan_id = #{planId} AND is_deleted = FALSE
              AND exec_date BETWEEN #{fromDate} AND #{toDate}
            ORDER BY exec_date DESC, day_index ASC, plan_item_id ASC, set_no ASC
            """)
    List<PlanExecution> selectByPlanAndRange(@Param("planId") Long planId,
                                             @Param("fromDate") LocalDate fromDate,
                                             @Param("toDate") LocalDate toDate);

    /** 全历史打卡天数（distinct 日期），用于总进度 */
    @Select("""
            SELECT COUNT(DISTINCT exec_date) FROM plan_execution
            WHERE plan_id = #{planId} AND is_deleted = FALSE
            """)
    int countCheckinDays(@Param("planId") Long planId);

    /** 用户区间内有训练打卡的日期（跨计划 distinct），供健康趋势派生“当日是否训练” */
    @Select("""
            SELECT DISTINCT exec_date FROM plan_execution
            WHERE user_id = #{userId} AND exec_date BETWEEN #{fromDate} AND #{toDate}
              AND is_deleted = FALSE
            """)
    List<LocalDate> selectCheckinDates(@Param("userId") Long userId,
                                       @Param("fromDate") LocalDate fromDate,
                                       @Param("toDate") LocalDate toDate);
}
