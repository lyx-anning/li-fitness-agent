package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.PlanDayAdjustment;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/**
 * plan_day_adjustment 当日调整 Mapper：批量写入、同日重调覆盖（软删再插）、详情合并查询。
 *
 * <p>归属在服务层经 training_plan 校验，查询按 plan_id + 软删过滤走部分索引。
 *
 * @author lyx-anning
 */
@Mapper
public interface PlanDayAdjustmentMapper {

    @Insert("""
            <script>
            INSERT INTO plan_day_adjustment (plan_id, user_id, adjust_date, day_index,
                    mode, reason, items_json,
                    is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES
            <foreach collection="rows" item="r" separator=",">
                (#{r.planId}, #{r.userId}, #{r.adjustDate}, #{r.dayIndex},
                 #{r.mode}, #{r.reason}, #{r.itemsJson},
                 FALSE, CURRENT_TIMESTAMP, #{r.createdBy}, CURRENT_TIMESTAMP, #{r.updatedBy})
            </foreach>
            </script>
            """)
    int insertBatch(@Param("rows") List<PlanDayAdjustment> rows);

    /** 重调覆盖语义：软删这些日期上的旧调整 */
    @Update("""
            <script>
            UPDATE plan_day_adjustment
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE plan_id = #{planId} AND is_deleted = FALSE
              AND adjust_date IN
              <foreach collection="dates" item="d" open="(" separator="," close=")">#{d}</foreach>
            </script>
            """)
    int softDeleteByDates(@Param("planId") Long planId,
                          @Param("dates") List<LocalDate> dates,
                          @Param("operatorId") Long operatorId);

    @Select("""
            SELECT * FROM plan_day_adjustment
            WHERE plan_id = #{planId} AND is_deleted = FALSE
              AND adjust_date BETWEEN #{fromDate} AND #{toDate}
            ORDER BY adjust_date ASC
            """)
    List<PlanDayAdjustment> selectByPlanAndRange(@Param("planId") Long planId,
                                                 @Param("fromDate") LocalDate fromDate,
                                                 @Param("toDate") LocalDate toDate);
}
