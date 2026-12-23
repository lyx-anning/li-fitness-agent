package com.seldon.fitnessagent.tool;

import com.seldon.fitnessagent.model.UserProfile;
import com.seldon.fitnessagent.service.UserAccountService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;

/**
 * 用户档案保存工具：供 Agent 在对话中收集到用户个人信息后调用，写入/更新 user_profile 表。
 *
 * <p>当前用户身份通过 Spring AI 的 {@link ToolContext} 传入（key = "userId"），
 * 而非依赖 ThreadLocal，保证在流式/虚拟线程等异步场景下也能正确定位用户。
 *
 * <p>所有字段可选，仅更新本次提供的字段（增量保存），支持多轮对话逐步补全。
 *
 * @author lyx-anning
 */
@Slf4j
@Component
public class UserProfileTool {

    public static final String TOOL_NAME = "save_user_profile";
    public static final String CTX_USER_ID = "userId";

    private final UserAccountService userAccountService;

    public UserProfileTool(UserAccountService userAccountService) {
        this.userAccountService = userAccountService;
    }

    @Tool(name = TOOL_NAME, description = """
            保存或更新当前用户的健身档案。当用户在对话中提供了性别、身高、体重、健身目标、\
            训练经验、每周训练频次、伤病情况、饮食禁忌等个人信息时调用；\
            只需传入本次收集到的字段，未提供的字段保持不变，可多轮增量更新。\
            """)
    public String saveUserProfile(
            @ToolParam(required = false, description = "性别：0未知 / 1男 / 2女") Integer gender,
            @ToolParam(required = false, description = "身高，单位 cm") Double heightCm,
            @ToolParam(required = false, description = "当前体重，单位 kg") Double currentWeightKg,
            @ToolParam(required = false, description = "目标体重，单位 kg") Double targetWeightKg,
            @ToolParam(required = false, description = "健身目标：增肌 / 减脂 / 塑形") String fitnessGoal,
            @ToolParam(required = false, description = "训练经验：新手 / 中级 / 高级") String trainingExperience,
            @ToolParam(required = false, description = "每周可训练天数") Integer weeklyTrainingDays,
            @ToolParam(required = false, description = "是否有伤病") Boolean hasInjury,
            @ToolParam(required = false, description = "伤病部位或描述") String injuryDesc,
            @ToolParam(required = false, description = "饮食禁忌或偏好") String dietaryRestrictions,
            ToolContext toolContext) {

        Long userId = resolveUserId(toolContext);
        if (userId == null) {
            return "未能识别当前登录用户，档案未保存。";
        }

        UserProfile profile = new UserProfile();
        profile.setUserId(userId);
        if (gender != null) {
            profile.setGender(gender);
        }
        if (heightCm != null) {
            profile.setHeightCm(BigDecimal.valueOf(heightCm));
        }
        if (currentWeightKg != null) {
            profile.setCurrentWeightKg(BigDecimal.valueOf(currentWeightKg));
        }
        if (targetWeightKg != null) {
            profile.setTargetWeightKg(BigDecimal.valueOf(targetWeightKg));
        }
        if (fitnessGoal != null && !fitnessGoal.isBlank()) {
            profile.setFitnessGoal(fitnessGoal.trim());
        }
        if (trainingExperience != null && !trainingExperience.isBlank()) {
            profile.setTrainingExperience(trainingExperience.trim());
        }
        if (weeklyTrainingDays != null) {
            profile.setWeeklyTrainingDays(weeklyTrainingDays);
        }
        if (hasInjury != null) {
            profile.setHasInjury(hasInjury);
        }
        if (injuryDesc != null && !injuryDesc.isBlank()) {
            profile.setInjuryDesc(injuryDesc.trim());
        }
        if (dietaryRestrictions != null && !dietaryRestrictions.isBlank()) {
            profile.setDietaryRestrictions(dietaryRestrictions.trim());
        }

        try {
            userAccountService.saveProfile(profile);
            log.info("对话内保存用户档案成功: userId={}", userId);
            return "用户档案已保存/更新。";
        } catch (Exception e) {
            log.error("保存用户档案失败: userId={}", userId, e);
            return "档案保存失败：" + e.getMessage();
        }
    }

    private Long resolveUserId(ToolContext toolContext) {
        if (toolContext == null || toolContext.getContext() == null) {
            return null;
        }
        Object raw = toolContext.getContext().get(CTX_USER_ID);
        if (raw == null) {
            return null;
        }
        if (raw instanceof Long l) {
            return l == 0L ? null : l;
        }
        try {
            long id = Long.parseLong(raw.toString());
            return id == 0L ? null : id;
        } catch (NumberFormatException e) {
            return null;
        }
    }
}
