package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.model.Exercise;
import com.seldon.fitnessagent.service.ExerciseService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 动作库接口：字典 + 列表查询。需登录（AuthInterceptor 保护 /exercise/**）。
 *
 * @author lyx-anning
 */
@Tag(name = "动作库", description = "训练动作字典与查询；需携带 Bearer 令牌")
@RestController
@RequestMapping("/exercise")
public class ExerciseController {

    @Resource
    private ExerciseService exerciseService;

    @Operation(summary = "字典项",
            description = "肌群/类别/器材/难度/禁忌五组 {code,label}，前端筛选项数据源")
    @GetMapping("/dicts")
    public Result<Map<String, List<ExerciseService.DictOption>>> dicts() {
        return Result.ok(exerciseService.dicts());
    }

    @Operation(summary = "动作列表",
            description = "公共库 + 本人自定义动作；muscle/equipment/difficulty 支持逗号分隔多值，keyword 匹配名称/英文/别名")
    @GetMapping("/list")
    public Result<List<Exercise>> list(
            @Parameter(description = "类别：STRENGTH/CARDIO/FLEXIBLE") @RequestParam(required = false) String category,
            @Parameter(description = "主肌群码，逗号分隔多选") @RequestParam(required = false) String muscle,
            @Parameter(description = "器材码，逗号分隔多选") @RequestParam(required = false) String equipment,
            @Parameter(description = "难度码，逗号分隔多选") @RequestParam(required = false) String difficulty,
            @Parameter(description = "名称/英文名/别名关键字") @RequestParam(required = false) String keyword) {
        return Result.ok(exerciseService.list(UserContext.userId(),
                category, muscle, equipment, difficulty, keyword));
    }
}
