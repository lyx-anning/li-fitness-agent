package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.mapper.PlanExecutionMapper;
import com.seldon.fitnessagent.mapper.UserDailyHealthRecordMapper;
import com.seldon.fitnessagent.mapper.UserProfileMapper;
import com.seldon.fitnessagent.model.HealthRecordRequest;
import com.seldon.fitnessagent.model.UserDailyHealthRecord;
import com.seldon.fitnessagent.model.UserProfile;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.*;

/**
 * 健康打卡服务单测：合并语义、校验、trainingDone 派生。
 *
 * @author lyx-anning
 */
@ExtendWith(MockitoExtension.class)
class UserHealthRecordServiceTest {

    @Mock
    private UserDailyHealthRecordMapper healthRecordMapper;

    @Mock
    private PlanExecutionMapper planExecutionMapper;

    @Mock
    private UserProfileMapper userProfileMapper;

    @InjectMocks
    private UserHealthRecordService service;

    private static final Long USER_ID = 32L;

    private static HealthRecordRequest request(LocalDate date, BigDecimal weightKg, Integer restingHr) {
        return new HealthRecordRequest(date, weightKg, null, restingHr, null,
                null, null, null, null, null, null);
    }

    @Test
    void saveNewRecordAndDeriveTrainingDone() {
        LocalDate today = LocalDate.now();
        when(healthRecordMapper.selectByUserAndDate(USER_ID, today)).thenReturn(null);
        when(planExecutionMapper.selectCheckinDates(USER_ID, today, today)).thenReturn(List.of(today));

        UserDailyHealthRecord saved = service.save(USER_ID, request(null, new BigDecimal("70.5"), 60));

        assertEquals(today, saved.getRecordDate());
        assertEquals(new BigDecimal("70.5"), saved.getWeightKg());
        assertTrue(saved.getTrainingDone(), "当天有训练打卡应派生为 true");
        verify(healthRecordMapper).upsert(any(UserDailyHealthRecord.class));
    }

    @Test
    void saveMergesNonNullFieldsOntoExisting() {
        LocalDate today = LocalDate.now();
        UserDailyHealthRecord existing = new UserDailyHealthRecord();
        existing.setId(9L);
        existing.setUserId(USER_ID);
        existing.setRecordDate(today);
        existing.setWeightKg(new BigDecimal("71.0"));
        when(healthRecordMapper.selectByUserAndDate(USER_ID, today)).thenReturn(existing);
        when(planExecutionMapper.selectCheckinDates(eq(USER_ID), any(), any())).thenReturn(List.of());

        // 本次只补静息心率
        service.save(USER_ID, request(null, null, 58));

        ArgumentCaptor<UserDailyHealthRecord> captor = ArgumentCaptor.forClass(UserDailyHealthRecord.class);
        verify(healthRecordMapper).upsert(captor.capture());
        UserDailyHealthRecord upserted = captor.getValue();
        assertEquals(new BigDecimal("71.0"), upserted.getWeightKg(), "未传字段应保留旧值");
        assertEquals(58, upserted.getRestingHr());
    }

    @Test
    void rejectsFutureDateEmptyAndOutOfRange() {
        BizException future = assertThrows(BizException.class,
                () -> service.save(USER_ID, request(LocalDate.now().plusDays(1), new BigDecimal("70"), null)));
        assertTrue(future.getMessage().contains("未来"));

        BizException empty = assertThrows(BizException.class,
                () -> service.save(USER_ID, request(null, null, null)));
        assertTrue(empty.getMessage().contains("至少"));

        BizException outOfRange = assertThrows(BizException.class, () -> service.save(USER_ID,
                new HealthRecordRequest(null, null, new BigDecimal("80"), null, null,
                        null, null, null, null, null, null)));
        assertTrue(outOfRange.getMessage().contains("体脂率"));
        verify(healthRecordMapper, never()).upsert(any());
    }

    @Test
    void weightSyncedToProfileWhenLatestRecord() {
        LocalDate today = LocalDate.now();
        when(healthRecordMapper.selectByUserAndDate(USER_ID, today)).thenReturn(null);
        when(planExecutionMapper.selectCheckinDates(eq(USER_ID), any(), any())).thenReturn(List.of());
        // upsert 后 MAX 日期即今天（含本次）
        when(healthRecordMapper.selectMaxWeightRecordDate(USER_ID)).thenReturn(today);
        UserProfile profile = new UserProfile();
        profile.setUserId(USER_ID);
        when(userProfileMapper.selectByUserId(USER_ID)).thenReturn(profile);

        service.save(USER_ID, request(null, new BigDecimal("69.8"), null));

        ArgumentCaptor<UserProfile> captor = ArgumentCaptor.forClass(UserProfile.class);
        verify(userProfileMapper).updateByUserId(captor.capture());
        assertEquals(new BigDecimal("69.8"), captor.getValue().getCurrentWeightKg());
        assertEquals(USER_ID, captor.getValue().getUserId());
    }

    @Test
    void olderBackfillDoesNotTouchProfile() {
        LocalDate today = LocalDate.now();
        LocalDate yesterday = today.minusDays(1);
        when(healthRecordMapper.selectByUserAndDate(USER_ID, yesterday)).thenReturn(null);
        when(planExecutionMapper.selectCheckinDates(eq(USER_ID), any(), any())).thenReturn(List.of());
        // 已有更新的体重记录（今天），补录昨天不应覆盖当前值
        when(healthRecordMapper.selectMaxWeightRecordDate(USER_ID)).thenReturn(today);

        service.save(USER_ID, request(yesterday, new BigDecimal("71.2"), null));

        verify(userProfileMapper, never()).updateByUserId(any());
    }

    @Test
    void noProfileSkipsSyncWithoutError() {
        LocalDate today = LocalDate.now();
        when(healthRecordMapper.selectByUserAndDate(USER_ID, today)).thenReturn(null);
        when(planExecutionMapper.selectCheckinDates(eq(USER_ID), any(), any())).thenReturn(List.of());
        when(healthRecordMapper.selectMaxWeightRecordDate(USER_ID)).thenReturn(today);
        when(userProfileMapper.selectByUserId(USER_ID)).thenReturn(null);

        assertDoesNotThrow(() -> service.save(USER_ID, request(null, new BigDecimal("70"), null)));
        verify(userProfileMapper, never()).updateByUserId(any());
    }

    @Test
    void listRecentDerivesTrainingDonePerDate() {
        LocalDate today = LocalDate.now();
        UserDailyHealthRecord day1 = new UserDailyHealthRecord();
        day1.setRecordDate(today.minusDays(1));
        UserDailyHealthRecord day2 = new UserDailyHealthRecord();
        day2.setRecordDate(today);
        when(healthRecordMapper.selectRange(eq(USER_ID), any(), any())).thenReturn(List.of(day1, day2));
        when(planExecutionMapper.selectCheckinDates(eq(USER_ID), any(), any())).thenReturn(List.of(today));

        List<UserDailyHealthRecord> rows = service.listRecent(USER_ID, 30);

        assertFalse(rows.get(0).getTrainingDone());
        assertTrue(rows.get(1).getTrainingDone());
    }

    @Test
    void listRecentValidatesDays() {
        assertThrows(BizException.class, () -> service.listRecent(USER_ID, 0));
        assertThrows(BizException.class, () -> service.listRecent(USER_ID, 91));
        verifyNoInteractions(healthRecordMapper);
    }
}
