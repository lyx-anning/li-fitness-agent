package com.seldon.fitnessagent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.mapper.PlanDayAdjustmentMapper;
import com.seldon.fitnessagent.mapper.TrainingPlanItemMapper;
import com.seldon.fitnessagent.mapper.TrainingPlanMapper;
import com.seldon.fitnessagent.model.PlanAdjustRequest;
import com.seldon.fitnessagent.model.PlanDayAdjustment;
import com.seldon.fitnessagent.model.TrainingPlan;
import com.seldon.fitnessagent.model.TrainingPlanItem;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 当日计划调整（方案A）：状态差/生病时对具体日期做临时降级，只写 plan_day_adjustment，
 * 周模板 training_plan_item 不动；同日重调=软删旧行再插入（覆盖语义，对齐 M2 打卡）。
 *
 * <p>日期→模板日映射约定：day_index = ((date - 计划创建日) mod 7) + 1，服务端派生，调用方不传。
 *
 * @author lyx-anning
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class PlanAdjustService {

    /** 降级快照的单个动作项（LIGHTEN 后强度） */
    public record AdjustedItem(
            Long planItemId,
            String actionName,
            String category,
            Integer sets,
            String reps,
            BigDecimal weightKg,
            Integer durationMin) {
    }

    /** 某天的调整视图；REST 时 items 为空（整日休息） */
    public record DayAdjustment(
            LocalDate adjustDate,
            Integer dayIndex,
            String mode,
            String reason,
            List<AdjustedItem> items) {
    }

    private static final Set<String> MODES = Set.of("LIGHTEN", "REST");
    private static final int MAX_REST_DAYS = 7;
    private static final int REASON_MAX = 120;
    /** 详情合并时向过去回看的窗口（天） */
    private static final int LOOKBACK_DAYS = 31;

    private final TrainingPlanMapper trainingPlanMapper;
    private final TrainingPlanItemMapper trainingPlanItemMapper;
    private final PlanDayAdjustmentMapper adjustmentMapper;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    /**
     * 提交当日调整：LIGHTEN 单日降容量；REST 自 adjustDate 连续 days 天（1-7）转休息，
     * 遇模板休息日自动跳过。返回本次生效的调整列表。
     */
    public List<DayAdjustment> adjust(Long userId, Long planId, PlanAdjustRequest req) {
        TrainingPlan plan = requirePlan(userId, planId);
        String mode = req.mode() == null ? "" : req.mode().trim().toUpperCase();
        if (!MODES.contains(mode)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "mode 仅支持 LIGHTEN / REST");
        }
        LocalDate start = parseDate(req.adjustDate());
        LocalDate createdDate = plan.getCreatedAt() == null
                ? LocalDate.now() : plan.getCreatedAt().toLocalDate();
        LocalDate endDate = createdDate.plusWeeks(plan.getWeeks() == null ? 4 : plan.getWeeks()).minusDays(1);
        if (start.isBefore(createdDate)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "调整日期不能早于计划开始日");
        }
        if (start.isAfter(endDate)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "调整日期超出计划周期（至 " + endDate + "）");
        }
        int days = "REST".equals(mode)
                ? Math.max(1, Math.min(MAX_REST_DAYS, req.days() == null ? 1 : req.days()))
                : 1;
        String reason = req.reason() == null || req.reason().isBlank()
                ? null : req.reason().trim();
        if (reason != null && reason.length() > REASON_MAX) {
            reason = reason.substring(0, REASON_MAX);
        }

        Map<Integer, List<TrainingPlanItem>> byDay = trainingPlanItemMapper
                .selectByPlanId(planId).stream()
                .collect(Collectors.groupingBy(TrainingPlanItem::getDayIndex));

        List<PlanDayAdjustment> rows = new ArrayList<>();
        for (int i = 0; i < days; i++) {
            LocalDate date = start.plusDays(i);
            if (date.isAfter(endDate)) {
                break;
            }
            int dayIndex = deriveDayIndex(createdDate, date);
            List<TrainingPlanItem> items = byDay.get(dayIndex);
            if (items == null || items.isEmpty() || isRestDay(items)) {
                // REST 连休遇模板休息日跳过；LIGHTEN 命中休息日属无效请求
                if ("LIGHTEN".equals(mode)) {
                    throw new BizException(ErrorCode.BAD_REQUEST,
                            date + " 是计划休息日，无需降容量");
                }
                continue;
            }
            PlanDayAdjustment row = new PlanDayAdjustment();
            row.setPlanId(planId);
            row.setUserId(userId);
            row.setAdjustDate(date);
            row.setDayIndex(dayIndex);
            row.setMode(mode);
            row.setReason(reason);
            row.setItemsJson("LIGHTEN".equals(mode) ? lightenSnapshot(items) : null);
            row.setCreatedBy(userId);
            row.setUpdatedBy(userId);
            rows.add(row);
        }
        if (rows.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "所选日期均为休息日或超出计划周期，无需调整");
        }

        List<LocalDate> dates = rows.stream().map(PlanDayAdjustment::getAdjustDate).toList();
        transactionTemplate.executeWithoutResult(status -> {
            adjustmentMapper.softDeleteByDates(planId, dates, userId);
            adjustmentMapper.insertBatch(rows);
        });
        log.info("计划 {} 用户 {} 提交 {} 调整 {} 天", planId, userId, mode, rows.size());
        return rows.stream().map(this::toView).toList();
    }

    /** 详情合并用：回看窗口内 + 计划周期内的全部生效调整 */
    public List<DayAdjustment> listForPlan(TrainingPlan plan) {
        LocalDate today = LocalDate.now();
        LocalDate createdDate = plan.getCreatedAt() == null
                ? today : plan.getCreatedAt().toLocalDate();
        LocalDate endDate = createdDate.plusWeeks(plan.getWeeks() == null ? 4 : plan.getWeeks()).minusDays(1);
        return adjustmentMapper
                .selectByPlanAndRange(plan.getId(), today.minusDays(LOOKBACK_DAYS), endDate).stream()
                .map(this::toView)
                .toList();
    }

    /** 撤销某日调整（幂等，不存在也返回成功） */
    public void cancel(Long userId, Long planId, LocalDate date) {
        requirePlan(userId, planId);
        adjustmentMapper.softDeleteByDates(planId, List.of(date), userId);
    }

    // ------------------------------------------------------------------ private

    private TrainingPlan requirePlan(Long userId, Long planId) {
        if (userId == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先登录");
        }
        TrainingPlan plan = trainingPlanMapper.selectByIdAndUser(planId, userId);
        if (plan == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "训练计划不存在");
        }
        return plan;
    }

    private LocalDate parseDate(String raw) {
        if (raw == null || raw.isBlank()) {
            return LocalDate.now();
        }
        try {
            return LocalDate.parse(raw.trim());
        } catch (DateTimeParseException e) {
            throw new BizException(ErrorCode.BAD_REQUEST, "日期格式应为 yyyy-MM-dd");
        }
    }

    private int deriveDayIndex(LocalDate createdDate, LocalDate date) {
        long offset = ChronoUnit.DAYS.between(createdDate, date);
        return (int) Math.floorMod(offset, 7) + 1;
    }

    private boolean isRestDay(List<TrainingPlanItem> items) {
        return items.stream().allMatch(i -> Boolean.TRUE.equals(i.getRest()));
    }

    /** LIGHTEN 规则降级：组数×0.6（≥1）、重量×0.8（1 位小数）、有氧时长×0.7（≥5），次数不变 */
    private String lightenSnapshot(List<TrainingPlanItem> items) {
        List<AdjustedItem> reduced = items.stream().map(i -> new AdjustedItem(
                i.getId(),
                i.getActionName(),
                i.getCategory(),
                i.getSets() == null ? null : Math.max(1, (int) (i.getSets() * 0.6)),
                i.getReps(),
                i.getWeightKg() == null ? null
                        : i.getWeightKg().multiply(new BigDecimal("0.8")).setScale(1, RoundingMode.HALF_UP),
                i.getDurationMin() == null ? null
                        : Math.max(5, (int) (i.getDurationMin() * 0.7))))
                .toList();
        try {
            return objectMapper.writeValueAsString(reduced);
        } catch (Exception e) {
            throw new IllegalStateException("降级明细序列化失败", e);
        }
    }

    private DayAdjustment toView(PlanDayAdjustment row) {
        return new DayAdjustment(row.getAdjustDate(), row.getDayIndex(), row.getMode(),
                row.getReason(), parseItems(row.getItemsJson()));
    }

    private List<AdjustedItem> parseItems(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, new TypeReference<>() {
            });
        } catch (Exception e) {
            log.warn("plan_day_adjustment id={} items_json 解析失败，按空明细返回", e.getMessage());
            return List.of();
        }
    }
}
