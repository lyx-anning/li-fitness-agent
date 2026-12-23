package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.mapper.PlanExecutionMapper;
import com.seldon.fitnessagent.mapper.UserDailyHealthRecordMapper;
import com.seldon.fitnessagent.mapper.UserProfileMapper;
import com.seldon.fitnessagent.model.HealthRecordRequest;
import com.seldon.fitnessagent.model.UserDailyHealthRecord;
import com.seldon.fitnessagent.model.UserProfile;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * 每日健康打卡：upsert（非空字段合并）+ 趋势查询。
 *
 * <p>与训练计划打卡的分工：本服务记录"身体状态"（体重/体脂/心率等日汇总），
 * "当日是否训练"（trainingDone）不接收手填，查询时由 plan_execution 打卡记录派生，
 * 避免同一事实出现两个写入源。
 *
 * @author lyx-anning
 */
@Service
@RequiredArgsConstructor
public class UserHealthRecordService {

    private static final int MAX_RANGE_DAYS = 90;

    private final UserDailyHealthRecordMapper healthRecordMapper;
    private final PlanExecutionMapper planExecutionMapper;
    private final UserProfileMapper userProfileMapper;

    /** 打卡：同日重复提交 = 在已有记录上合并非空字段后整行 upsert。 */
    @Transactional
    public UserDailyHealthRecord save(Long userId, HealthRecordRequest request) {
        LocalDate date = request.recordDate() == null ? LocalDate.now() : request.recordDate();
        if (date.isAfter(LocalDate.now())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "记录日期不能是未来");
        }
        validateRanges(request);
        requireAtLeastOneMetric(request);

        UserDailyHealthRecord existing = healthRecordMapper.selectByUserAndDate(userId, date);
        UserDailyHealthRecord merged = existing != null ? existing : new UserDailyHealthRecord();
        merged.setUserId(userId);
        merged.setRecordDate(date);
        // 非空覆盖：允许"今早只记体重、晚上补训练时长"的分次打卡
        if (request.weightKg() != null) merged.setWeightKg(request.weightKg());
        if (request.bodyFatPercent() != null) merged.setBodyFatPercent(request.bodyFatPercent());
        if (request.restingHr() != null) merged.setRestingHr(request.restingHr());
        if (request.trainingMinutes() != null) merged.setTrainingMinutes(request.trainingMinutes());
        if (request.sleepHours() != null) merged.setSleepHours(request.sleepHours());
        if (request.exerciseCalories() != null) merged.setExerciseCalories(request.exerciseCalories());
        if (request.intakeCalories() != null) merged.setIntakeCalories(request.intakeCalories());
        if (request.waterMl() != null) merged.setWaterMl(request.waterMl());
        if (request.steps() != null) merged.setSteps(request.steps());
        if (request.note() != null && !request.note().isBlank()) merged.setNote(request.note());
        if (merged.getTrainingDone() == null) merged.setTrainingDone(false); // 列 NOT NULL，实际值查询时派生
        merged.setCreatedBy(userId);
        merged.setUpdatedBy(userId);
        healthRecordMapper.upsert(merged);
        syncProfileWeight(userId, date, request.weightKg());
        return withDerivedTrainingDone(userId, date, merged);
    }

    /**
     * 打卡体重同步档案当前体重（只前进不后退）：本次传了体重且记录日 >= 已有体重记录最大日期才写，
     * 补录旧体重不覆盖当前值；未建档则跳过，不凭空建。
     */
    private void syncProfileWeight(Long userId, LocalDate recordDate, BigDecimal weightKg) {
        if (weightKg == null) {
            return;
        }
        LocalDate latest = healthRecordMapper.selectMaxWeightRecordDate(userId);
        if (latest != null && recordDate.isBefore(latest)) {
            return;
        }
        UserProfile profile = userProfileMapper.selectByUserId(userId);
        if (profile == null) {
            return;
        }
        UserProfile patch = new UserProfile();
        patch.setUserId(userId);
        patch.setCurrentWeightKg(weightKg);
        patch.setUpdatedBy(userId);
        userProfileMapper.updateByUserId(patch);
    }

    /** 趋势查询：近 days 天（1-90，默认 30），record_date 正序，trainingDone 由计划打卡派生。 */
    public List<UserDailyHealthRecord> listRecent(Long userId, Integer days) {
        int span = days == null ? 30 : days;
        if (span < 1 || span > MAX_RANGE_DAYS) {
            throw new BizException(ErrorCode.BAD_REQUEST, "days 需在 1-" + MAX_RANGE_DAYS + " 之间");
        }
        LocalDate end = LocalDate.now();
        LocalDate start = end.minusDays(span - 1L);
        List<UserDailyHealthRecord> rows = healthRecordMapper.selectRange(userId, start, end);
        if (rows.isEmpty()) {
            return rows;
        }
        Set<LocalDate> trainedDates = new HashSet<>(
                planExecutionMapper.selectCheckinDates(userId, start, end));
        rows.forEach(row -> row.setTrainingDone(trainedDates.contains(row.getRecordDate())));
        return rows;
    }

    private UserDailyHealthRecord withDerivedTrainingDone(Long userId, LocalDate date,
                                                          UserDailyHealthRecord record) {
        Set<LocalDate> trainedDates = new HashSet<>(
                planExecutionMapper.selectCheckinDates(userId, date, date));
        record.setTrainingDone(trainedDates.contains(date));
        return record;
    }

    private void requireAtLeastOneMetric(HealthRecordRequest request) {
        boolean empty = request.weightKg() == null && request.bodyFatPercent() == null
                && request.restingHr() == null && request.trainingMinutes() == null
                && request.sleepHours() == null && request.exerciseCalories() == null
                && request.intakeCalories() == null && request.waterMl() == null
                && request.steps() == null
                && (request.note() == null || request.note().isBlank());
        if (empty) {
            throw new BizException(ErrorCode.BAD_REQUEST, "请至少填写一项身体数据");
        }
    }

    private void validateRanges(HealthRecordRequest request) {
        checkRange("体重", request.weightKg(), new BigDecimal("20"), new BigDecimal("500"));
        checkRange("体脂率", request.bodyFatPercent(), new BigDecimal("1"), new BigDecimal("70"));
        checkInt("静息心率", request.restingHr(), 20, 250);
        checkInt("训练时长", request.trainingMinutes(), 0, 1440);
        checkRange("睡眠时长", request.sleepHours(), BigDecimal.ZERO, new BigDecimal("24"));
        checkInt("运动消耗", request.exerciseCalories(), 0, 20000);
        checkInt("摄入热量", request.intakeCalories(), 0, 20000);
        checkInt("饮水量", request.waterMl(), 0, 20000);
        checkInt("步数", request.steps(), 0, 200000);
    }

    private void checkRange(String name, BigDecimal value, BigDecimal min, BigDecimal max) {
        if (value != null && (value.compareTo(min) < 0 || value.compareTo(max) > 0)) {
            throw new BizException(ErrorCode.BAD_REQUEST, name + "需在 " + min + "-" + max + " 之间");
        }
    }

    private void checkInt(String name, Integer value, int min, int max) {
        if (value != null && (value < min || value > max)) {
            throw new BizException(ErrorCode.BAD_REQUEST, name + "需在 " + min + "-" + max + " 之间");
        }
    }
}
