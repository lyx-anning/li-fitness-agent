package com.seldon.fitnessagent.mapper;

import com.seldon.fitnessagent.model.UserDailyHealthRecord;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

import java.time.LocalDate;
import java.util.List;

/**
 * user_daily_health_record 的 MyBatis Mapper。
 *
 * <p>依赖 map-underscore-to-camel-case 做列名映射；查询过滤 is_deleted = FALSE，删除走软删除。
 * <p>upsert 基于部分唯一索引 (user_id, record_date) WHERE is_deleted = FALSE。
 *
 * @author lyx-anning
 */
@Mapper
public interface UserDailyHealthRecordMapper {

    @Insert("""
            INSERT INTO user_daily_health_record (user_id, record_date, weight_kg,
                    body_fat_percent, resting_hr, training_minutes,
                    exercise_calories, intake_calories, protein_g, carbs_g, fat_g,
                    water_ml, sleep_hours, steps, note,
                    is_deleted, created_at, created_by, updated_at, updated_by)
            VALUES (#{userId}, #{recordDate}, #{weightKg},
                    #{bodyFatPercent}, #{restingHr}, #{trainingMinutes},
                    #{exerciseCalories}, #{intakeCalories}, #{proteinG}, #{carbsG}, #{fatG},
                    #{waterMl}, #{sleepHours}, #{steps}, #{note},
                    FALSE, CURRENT_TIMESTAMP, #{createdBy}, CURRENT_TIMESTAMP, #{updatedBy})
            ON CONFLICT (user_id, record_date) WHERE is_deleted = FALSE
            DO UPDATE SET
                weight_kg = EXCLUDED.weight_kg,
                body_fat_percent = EXCLUDED.body_fat_percent,
                resting_hr = EXCLUDED.resting_hr,
                training_minutes = EXCLUDED.training_minutes,
                exercise_calories = EXCLUDED.exercise_calories,
                intake_calories = EXCLUDED.intake_calories,
                protein_g = EXCLUDED.protein_g,
                carbs_g = EXCLUDED.carbs_g,
                fat_g = EXCLUDED.fat_g,
                water_ml = EXCLUDED.water_ml,
                sleep_hours = EXCLUDED.sleep_hours,
                steps = EXCLUDED.steps,
                note = EXCLUDED.note,
                updated_at = CURRENT_TIMESTAMP,
                updated_by = EXCLUDED.updated_by
            """)
    @Options(useGeneratedKeys = true, keyProperty = "id")
    int upsert(UserDailyHealthRecord record);

    @Select("""
            SELECT * FROM user_daily_health_record
            WHERE user_id = #{userId} AND record_date = #{recordDate} AND is_deleted = FALSE
            """)
    UserDailyHealthRecord selectByUserAndDate(@Param("userId") Long userId,
                                              @Param("recordDate") LocalDate recordDate);

    /** 最近一次带体重记录的日期，用于“打卡体重同步档案当前体重”的新旧判定；无则 null */
    @Select("""
            SELECT MAX(record_date) FROM user_daily_health_record
            WHERE user_id = #{userId} AND weight_kg IS NOT NULL AND is_deleted = FALSE
            """)
    LocalDate selectMaxWeightRecordDate(@Param("userId") Long userId);

    @Select("""
            SELECT * FROM user_daily_health_record
            WHERE user_id = #{userId} AND is_deleted = FALSE
            ORDER BY record_date DESC
            LIMIT 1
            """)
    UserDailyHealthRecord selectLatestByUserId(@Param("userId") Long userId);

    @Select("""
            SELECT * FROM user_daily_health_record
            WHERE user_id = #{userId}
              AND record_date BETWEEN #{startDate} AND #{endDate}
              AND is_deleted = FALSE
            ORDER BY record_date ASC
            """)
    List<UserDailyHealthRecord> selectRange(@Param("userId") Long userId,
                                           @Param("startDate") LocalDate startDate,
                                           @Param("endDate") LocalDate endDate);

    @Update("""
            UPDATE user_daily_health_record
            SET is_deleted = TRUE, updated_at = CURRENT_TIMESTAMP, updated_by = #{operatorId}
            WHERE id = #{id} AND is_deleted = FALSE
            """)
    int softDelete(@Param("id") Long id, @Param("operatorId") Long operatorId);
}
