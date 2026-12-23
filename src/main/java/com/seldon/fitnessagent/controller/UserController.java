package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.model.HealthRecordRequest;
import com.seldon.fitnessagent.model.UserAccount;
import com.seldon.fitnessagent.model.UserDailyHealthRecord;
import com.seldon.fitnessagent.model.UserProfile;
import com.seldon.fitnessagent.service.UserAccountService;
import com.seldon.fitnessagent.service.UserHealthRecordService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 当前用户信息与档案接口：查询登录用户、身体档案的增改查。
 *
 * <p>与认证类 {@link AuthController} 分离；本控制器所有接口需携带 Bearer 令牌，由 AuthInterceptor 校验。
 * <p>userId 一律以令牌身份为准，不接受请求体/参数传入，防止越权访问他人档案。
 *
 * @author lyx-anning
 */
@Tag(name = "用户与档案", description = "查询当前登录用户、身体档案的增改查；需携带 Bearer 令牌，userId 以令牌身份为准")
@RestController
@RequestMapping("/user")
public class UserController {

    @Resource
    private UserAccountService userAccountService;

    @Resource
    private UserHealthRecordService userHealthRecordService;

    /** 查询当前登录用户信息。 */
    @Operation(summary = "查询当前用户", description = "返回令牌对应的登录用户信息")
    @GetMapping("/me")
    public Result<UserAccount> me() {
        return Result.ok(userAccountService.getAccount(currentUserId()));
    }

    /** 查询当前登录用户的档案。 */
    @Operation(summary = "查询用户档案", description = "返回当前登录用户的身体档案")
    @GetMapping("/profile")
    public Result<UserProfile> getProfile() {
        return Result.ok(userAccountService.getProfile(currentUserId()));
    }

    /** 新增或更新当前登录用户的档案。 */
    @Operation(summary = "保存用户档案", description = "新增或更新当前登录用户的身体档案（userId 强制取自令牌）")
    @PostMapping("/profile")
    public Result<UserProfile> saveProfile(@RequestBody UserProfile profile) {
        profile.setUserId(currentUserId());
        return Result.ok(userAccountService.saveProfile(profile));
    }

    /** 每日健康打卡：同日重提=非空字段合并更新。 */
    @Operation(summary = "健康打卡", description = "记录当日身体数据；同日重复提交合并非空字段；trainingDone 由训练打卡派生、不可手填")
    @PostMapping("/health-record")
    public Result<UserDailyHealthRecord> saveHealthRecord(@RequestBody HealthRecordRequest request) {
        return Result.ok(userHealthRecordService.save(currentUserId(), request));
    }

    /** 健康趋势：近 days 天记录正序，供曲线图。 */
    @Operation(summary = "健康趋势", description = "近 days 天（1-90，默认 30）打卡记录，record_date 正序；trainingDone 为派生只读")
    @GetMapping("/health-records")
    public Result<List<UserDailyHealthRecord>> healthRecords(
            @RequestParam(required = false) Integer days) {
        return Result.ok(userHealthRecordService.listRecent(currentUserId(), days));
    }

    /** 当前登录用户 id：/user/** 已由 AuthInterceptor 保证令牌有效，userId 恒非空。 */
    private Long currentUserId() {
        return UserContext.userId();
    }
}
