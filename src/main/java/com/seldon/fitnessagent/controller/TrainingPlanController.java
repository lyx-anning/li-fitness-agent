package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.model.PlanAdjustRequest;
import com.seldon.fitnessagent.model.PlanCheckinRequest;
import com.seldon.fitnessagent.model.PlanGenerateRequest;
import com.seldon.fitnessagent.model.TrainingPlan;
import com.seldon.fitnessagent.service.PlanAdjustService;
import com.seldon.fitnessagent.service.PlanCheckinService;
import com.seldon.fitnessagent.service.TrainingPlanService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

/**
 * 训练计划接口：AI 生成（受控候选集+结构化输出）、列表、详情、状态、删除、打卡与回看。
 * 需登录（AuthInterceptor 保护 /plan/**），归属校验在服务层。
 *
 * @author lyx-anning
 */
@Tag(name = "训练计划", description = "AI 自动生成结构化训练计划；需携带 Bearer 令牌")
@RestController
@RequestMapping("/plan")
public class TrainingPlanController {

    @Resource
    private TrainingPlanService trainingPlanService;

    @Resource
    private PlanCheckinService planCheckinService;

    @Resource
    private PlanAdjustService planAdjustService;

    @Operation(summary = "AI 生成训练计划",
            description = "从动作库候选集受控生成一周训练模板并落库；同步返回计划详情（约 10-30 秒）")
    @PostMapping("/generate")
    public Result<TrainingPlanService.PlanView> generate(@RequestBody PlanGenerateRequest request) {
        return Result.ok(trainingPlanService.generate(UserContext.userId(), request));
    }

    @Operation(summary = "生成前预检",
            description = "返回档案完成度、缺项与基于档案的建议默认值；前端据此弹窗引导补档案并预填生成向导")
    @GetMapping("/preflight")
    public Result<TrainingPlanService.PlanPreflight> preflight() {
        return Result.ok(trainingPlanService.preflight(UserContext.userId()));
    }

    @Operation(summary = "我的计划列表", description = "按更新时间倒序")
    @GetMapping("/list")
    public Result<List<TrainingPlan>> list() {
        return Result.ok(trainingPlanService.list(UserContext.userId()));
    }

    @Operation(summary = "计划详情", description = "主表 + 周内明细 + 当日调整覆盖；非本人计划统一返回 404")
    @GetMapping("/{id}")
    public Result<TrainingPlanService.PlanView> detail(
            @Parameter(description = "计划 id") @PathVariable Long id) {
        return Result.ok(trainingPlanService.detail(UserContext.userId(), id));
    }

    @Operation(summary = "更新计划状态", description = "ACTIVE / PAUSED / DONE")
    @PutMapping("/{id}/status")
    public Result<Void> updateStatus(
            @Parameter(description = "计划 id") @PathVariable Long id,
            @Parameter(description = "目标状态") @RequestParam String status) {
        trainingPlanService.updateStatus(UserContext.userId(), id, status);
        return Result.ok(null);
    }

    @Operation(summary = "训练打卡",
            description = "提交某天各动作的实际完成组（组级）；同一动作项同日重复提交整组覆盖，day_index 由计划明细派生")
    @PostMapping("/{id}/checkin")
    public Result<PlanCheckinService.CheckinResult> checkin(
            @Parameter(description = "计划 id") @PathVariable Long id,
            @RequestBody PlanCheckinRequest request) {
        return Result.ok(planCheckinService.checkin(UserContext.userId(), id, request));
    }

    @Operation(summary = "打卡进度回看",
            description = "近 days 天（1-90）的按日明细 + 按动作进阶序列（重量/次数曲线）+ 汇总统计")
    @GetMapping("/{id}/history")
    public Result<PlanCheckinService.HistoryView> history(
            @Parameter(description = "计划 id") @PathVariable Long id,
            @Parameter(description = "回看天数，默认 28") @RequestParam(defaultValue = "28") int days) {
        return Result.ok(planCheckinService.history(UserContext.userId(), id, days));
    }

    @Operation(summary = "当日计划调整",
            description = "LIGHTEN 降容量（组数×0.6/重量×0.8/有氧×0.7，仅单日）或 REST 转休息（可连续 days 天，1-7）；"
                    + "只覆盖具体日期不动周模板，同日重调整组替换")
    @PostMapping("/{id}/adjust")
    public Result<List<PlanAdjustService.DayAdjustment>> adjust(
            @Parameter(description = "计划 id") @PathVariable Long id,
            @RequestBody PlanAdjustRequest request) {
        return Result.ok(planAdjustService.adjust(UserContext.userId(), id, request));
    }

    @Operation(summary = "撤销某日调整", description = "软删该日调整，恢复按模板执行；幂等")
    @DeleteMapping("/{id}/adjust")
    public Result<Void> cancelAdjust(
            @Parameter(description = "计划 id") @PathVariable Long id,
            @Parameter(description = "日期 yyyy-MM-dd") @RequestParam LocalDate date) {
        planAdjustService.cancel(UserContext.userId(), id, date);
        return Result.ok(null);
    }

    @Operation(summary = "删除计划", description = "软删除")
    @DeleteMapping("/{id}")
    public Result<Void> delete(@Parameter(description = "计划 id") @PathVariable Long id) {
        trainingPlanService.delete(UserContext.userId(), id);
        return Result.ok(null);
    }
}
