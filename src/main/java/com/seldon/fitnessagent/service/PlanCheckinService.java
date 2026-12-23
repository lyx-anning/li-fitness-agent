package com.seldon.fitnessagent.service;

import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.mapper.PlanExecutionMapper;
import com.seldon.fitnessagent.mapper.TrainingPlanItemMapper;
import com.seldon.fitnessagent.mapper.TrainingPlanMapper;
import com.seldon.fitnessagent.model.PlanCheckinRequest;
import com.seldon.fitnessagent.model.PlanExecution;
import com.seldon.fitnessagent.model.TrainingPlan;
import com.seldon.fitnessagent.model.TrainingPlanItem;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * 训练计划打卡服务（M2）：组级打卡落库 + 进度回看。
 *
 * <p>覆盖语义：同一 (execDate, planItemId) 重复提交先软删旧组再整组插入，
 * 支持逐动作增量打卡与事后修改；day_index 由计划明细派生，不信任调用方。
 * <p>回看一次返回两套视图：按日分组明细（日历回看）+ 按动作分组的组序列（重量进阶曲线）。
 *
 * @author lyx-anning
 */
@Service
public class PlanCheckinService {

    private static final int MAX_ITEMS_PER_REQUEST = 40;
    private static final int MAX_SETS_PER_ITEM = 30;
    private static final BigDecimal WEIGHT_MIN = new BigDecimal("0.5");
    private static final BigDecimal WEIGHT_MAX = new BigDecimal("500");

    private final TrainingPlanMapper trainingPlanMapper;
    private final TrainingPlanItemMapper trainingPlanItemMapper;
    private final PlanExecutionMapper planExecutionMapper;
    private final TransactionTemplate transactionTemplate;

    public PlanCheckinService(TrainingPlanMapper trainingPlanMapper,
                              TrainingPlanItemMapper trainingPlanItemMapper,
                              PlanExecutionMapper planExecutionMapper,
                              TransactionTemplate transactionTemplate) {
        this.trainingPlanMapper = trainingPlanMapper;
        this.trainingPlanItemMapper = trainingPlanItemMapper;
        this.planExecutionMapper = planExecutionMapper;
        this.transactionTemplate = transactionTemplate;
    }

    // -------------------------------------------------------------------- views

    /** 打卡结果摘要 */
    public record CheckinResult(LocalDate execDate, Integer dayIndex,
                                int itemCount, int totalSets, int completedSets) {
    }

    /** 回看视图：按日明细 + 按动作进阶序列 + 汇总 */
    public record HistoryView(List<DayView> days, List<ActionSeries> series, Summary summary) {
    }

    public record DayView(LocalDate execDate, Integer dayIndex, List<ItemGroup> items) {
    }

    public record ItemGroup(Long planItemId, String actionName, String category,
                            List<PlanExecution> sets) {
    }

    public record ActionSeries(Long planItemId, String actionName, String category,
                               List<SeriesPoint> points) {
    }

    /** 进阶曲线单点：一组 */
    public record SeriesPoint(LocalDate execDate, Integer setNo, Boolean completed,
                              Integer reps, BigDecimal weightKg, Integer durationMin) {
    }

    public record Summary(int totalCheckinDays, int plannedSessions,
                          int rangeDays, int rangeTotalSets, int rangeCompletedSets) {
    }

    // ------------------------------------------------------------------ checkin

    /**
     * 提交某天打卡：校验计划归属/日期/明细，按动作项整组替换落库。
     */
    public CheckinResult checkin(Long userId, Long planId, PlanCheckinRequest req) {
        if (userId == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先登录");
        }
        TrainingPlan plan = trainingPlanMapper.selectByIdAndUser(planId, userId);
        if (plan == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "训练计划不存在");
        }
        LocalDate execDate = resolveExecDate(req.execDate(), plan);

        if (req.items() == null || req.items().isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST, "items 不能为空");
        }
        if (req.items().size() > MAX_ITEMS_PER_REQUEST) {
            throw new BizException(ErrorCode.BAD_REQUEST, "单次最多打卡 " + MAX_ITEMS_PER_REQUEST + " 个动作");
        }

        Map<Long, TrainingPlanItem> itemMap = trainingPlanItemMapper.selectByPlanId(planId).stream()
                .collect(Collectors.toMap(TrainingPlanItem::getId, i -> i, (a, b) -> a));

        Set<Long> seen = new HashSet<>();
        List<PlanExecution> rows = new ArrayList<>();
        for (PlanCheckinRequest.ItemEntry entry : req.items()) {
            if (entry == null || entry.planItemId() == null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "存在缺少 planItemId 的打卡项");
            }
            if (!seen.add(entry.planItemId())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "planItemId " + entry.planItemId() + " 重复提交");
            }
            TrainingPlanItem item = itemMap.get(entry.planItemId());
            if (item == null) {
                throw new BizException(ErrorCode.BAD_REQUEST, "动作项 " + entry.planItemId() + " 不属于该计划");
            }
            if (Boolean.TRUE.equals(item.getRest())) {
                throw new BizException(ErrorCode.BAD_REQUEST, "第" + item.getDayIndex() + "天为休息日，无法打卡");
            }
            rows.addAll(buildRows(userId, planId, execDate, item, entry.sets()));
        }

        int dayIndex = rows.get(0).getDayIndex();
        if (rows.stream().anyMatch(r -> r.getDayIndex() != dayIndex)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "一次打卡只能提交同一个训练日（day_index 不一致）");
        }
        int completedSets = (int) rows.stream().filter(r -> Boolean.TRUE.equals(r.getCompleted())).count();

        List<Long> itemIds = List.copyOf(seen);
        transactionTemplate.executeWithoutResult(status -> {
            planExecutionMapper.softDeleteByItems(planId, execDate, itemIds, userId);
            planExecutionMapper.insertBatch(rows);
        });
        return new CheckinResult(execDate, dayIndex, itemIds.size(), rows.size(), completedSets);
    }

    // ------------------------------------------------------------------ history

    /**
     * 进度回看：近 days 天（1-90，默认 28）的按日明细 + 按动作进阶序列 + 汇总。
     */
    public HistoryView history(Long userId, Long planId, int days) {
        if (userId == null) {
            throw new BizException(ErrorCode.FORBIDDEN, "请先登录");
        }
        TrainingPlan plan = trainingPlanMapper.selectByIdAndUser(planId, userId);
        if (plan == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "训练计划不存在");
        }
        int window = Math.max(1, Math.min(90, days));
        LocalDate to = LocalDate.now();
        LocalDate from = to.minusDays(window - 1L);
        List<PlanExecution> rows = planExecutionMapper.selectByPlanAndRange(planId, from, to);

        // 按日分组（SQL 已按 exec_date DESC, day, item, set 排序，LinkedHashMap 保序）
        Map<LocalDate, List<PlanExecution>> byDate = new LinkedHashMap<>();
        // 按动作分组用于进阶曲线
        Map<Long, List<PlanExecution>> byItem = new LinkedHashMap<>();
        for (PlanExecution r : rows) {
            byDate.computeIfAbsent(r.getExecDate(), k -> new ArrayList<>()).add(r);
            byItem.computeIfAbsent(r.getPlanItemId(), k -> new ArrayList<>()).add(r);
        }

        List<DayView> dayViews = byDate.entrySet().stream()
                .map(e -> new DayView(e.getKey(), e.getValue().get(0).getDayIndex(),
                        groupByItem(e.getValue())))
                .toList();

        List<ActionSeries> series = byItem.entrySet().stream()
                .map(e -> {
                    List<PlanExecution> itemRows = e.getValue();
                    PlanExecution first = itemRows.get(0);
                    // SQL 是日期倒序，进阶曲线按时间正序给前端画折线
                    List<SeriesPoint> points = itemRows.reversed().stream()
                            .map(r -> new SeriesPoint(r.getExecDate(), r.getSetNo(), r.getCompleted(),
                                    r.getReps(), r.getWeightKg(), r.getDurationMin()))
                            .toList();
                    return new ActionSeries(e.getKey(), first.getActionName(), first.getCategory(), points);
                })
                .sorted((a, b) -> Long.compare(a.planItemId(), b.planItemId()))
                .toList();

        int totalSets = rows.size();
        int completedSets = (int) rows.stream().filter(r -> Boolean.TRUE.equals(r.getCompleted())).count();
        int plannedSessions = plan.getDaysPerWeek() == null || plan.getWeeks() == null
                ? 0 : plan.getDaysPerWeek() * plan.getWeeks();
        Summary summary = new Summary(
                planExecutionMapper.countCheckinDays(planId), plannedSessions,
                byDate.size(), totalSets, completedSets);
        return new HistoryView(dayViews, series, summary);
    }

    // ------------------------------------------------------------------ private

    private List<ItemGroup> groupByItem(List<PlanExecution> dayRows) {
        Map<Long, List<PlanExecution>> map = new LinkedHashMap<>();
        for (PlanExecution r : dayRows) {
            map.computeIfAbsent(r.getPlanItemId(), k -> new ArrayList<>()).add(r);
        }
        return map.entrySet().stream()
                .map(e -> new ItemGroup(e.getKey(), e.getValue().get(0).getActionName(),
                        e.getValue().get(0).getCategory(), e.getValue()))
                .toList();
    }

    private LocalDate resolveExecDate(String raw, TrainingPlan plan) {
        LocalDate execDate;
        if (raw == null || raw.isBlank()) {
            execDate = LocalDate.now();
        } else {
            try {
                execDate = LocalDate.parse(raw.trim());
            } catch (DateTimeParseException e) {
                throw new BizException(ErrorCode.BAD_REQUEST, "execDate 格式应为 yyyy-MM-dd");
            }
        }
        LocalDate today = LocalDate.now();
        if (execDate.isAfter(today)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "打卡日期不能是未来");
        }
        if (plan.getCreatedAt() != null && execDate.isBefore(plan.getCreatedAt().toLocalDate())) {
            throw new BizException(ErrorCode.BAD_REQUEST, "打卡日期不能早于计划创建日");
        }
        return execDate;
    }

    private List<PlanExecution> buildRows(Long userId, Long planId, LocalDate execDate,
                                          TrainingPlanItem item,
                                          List<PlanCheckinRequest.SetEntry> sets) {
        if (sets == null || sets.isEmpty()) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "动作「" + item.getActionName() + "」的 sets 不能为空");
        }
        if (sets.size() > MAX_SETS_PER_ITEM) {
            throw new BizException(ErrorCode.BAD_REQUEST,
                    "动作「" + item.getActionName() + "」单次最多 " + MAX_SETS_PER_ITEM + " 组");
        }
        String category = item.getCategory() == null
                ? "" : item.getCategory().trim().toUpperCase(Locale.ROOT);

        List<PlanExecution> rows = new ArrayList<>(sets.size());
        Set<Integer> usedNos = new HashSet<>();
        for (int i = 0; i < sets.size(); i++) {
            PlanCheckinRequest.SetEntry se = sets.get(i);
            if (se == null) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "动作「" + item.getActionName() + "」存在空组记录");
            }
            int setNo = se.setNo() == null ? i + 1 : se.setNo();
            if (setNo < 1 || setNo > MAX_SETS_PER_ITEM || !usedNos.add(setNo)) {
                throw new BizException(ErrorCode.BAD_REQUEST,
                        "动作「" + item.getActionName() + "」set_no 非法或重复: " + se.setNo());
            }
            boolean completed = se.completed() == null || Boolean.TRUE.equals(se.completed());
            validateSet(category, item.getActionName(), completed, se);

            PlanExecution row = new PlanExecution();
            row.setPlanId(planId);
            row.setUserId(userId);
            row.setExecDate(execDate);
            row.setDayIndex(item.getDayIndex());
            row.setPlanItemId(item.getId());
            row.setExerciseId(item.getExerciseId());
            row.setActionName(item.getActionName());
            row.setCategory(item.getCategory());
            row.setSetNo(setNo);
            row.setCompleted(completed);
            row.setReps(se.reps());
            row.setWeightKg(se.weightKg());
            row.setDurationMin(se.durationMin());
            row.setNotes(trimNotes(se.notes()));
            row.setCreatedBy(userId);
            row.setUpdatedBy(userId);
            rows.add(row);
        }
        return rows;
    }

    /** 完成组要有训练量可依类别校验；未完成组不强制 */
    private void validateSet(String category, String actionName, boolean completed,
                             PlanCheckinRequest.SetEntry se) {
        if (!completed) {
            return;
        }
        if ("STRENGTH".equals(category)) {
            boolean hasReps = se.reps() != null && se.reps() >= 1 && se.reps() <= 200;
            boolean hasWeight = se.weightKg() != null;
            if (se.reps() != null && !hasReps) {
                throw new BizException(ErrorCode.BAD_REQUEST, actionName + " 实际次数应在 1-200");
            }
            if (!hasReps && !hasWeight) {
                throw new BizException(ErrorCode.BAD_REQUEST, actionName + " 力量组需至少填写次数或重量");
            }
        }
        if ("CARDIO".equals(category)) {
            if (se.durationMin() == null || se.durationMin() < 1 || se.durationMin() > 600) {
                throw new BizException(ErrorCode.BAD_REQUEST, actionName + " 有氧组需填写时长 durationMin(1-600)");
            }
        }
        if (se.weightKg() != null
                && (se.weightKg().compareTo(WEIGHT_MIN) < 0 || se.weightKg().compareTo(WEIGHT_MAX) > 0)) {
            throw new BizException(ErrorCode.BAD_REQUEST, actionName + " 重量超出合理范围(0.5-500kg)");
        }
    }

    private String trimNotes(String notes) {
        if (notes == null || notes.isBlank()) {
            return null;
        }
        String s = notes.trim();
        return s.length() > 240 ? s.substring(0, 240) : s;
    }
}
