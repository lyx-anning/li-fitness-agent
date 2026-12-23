package com.seldon.fitnessagent.service;

import cn.hutool.core.util.StrUtil;
import com.seldon.fitnessagent.common.PromptSanitizer;
import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.mapper.UserAccountMapper;
import com.seldon.fitnessagent.mapper.UserProfileMapper;
import com.seldon.fitnessagent.model.UserAccount;
import com.seldon.fitnessagent.model.UserProfile;
import com.seldon.fitnessagent.model.enums.UserRole;
import lombok.extern.slf4j.Slf4j;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 账号服务：封装注册、登录校验（账号密码 / 微信 openid）与用户档案的增改查。
 *
 * <p>密码使用 BCrypt 哈希存储，绝不落明文。
 * <p>登录校验通过返回 {@link UserAccount}，失败抛业务异常，由上层 Controller / 全局异常处理转成响应。
 *
 * @author lyx-anning
 */
@Slf4j
@Service
public class UserAccountService {

    private final UserAccountMapper userAccountMapper;
    private final UserProfileMapper userProfileMapper;

    /** 仅做密码哈希/校验，不依赖 Spring Security 自动配置。 */
    private final PasswordEncoder passwordEncoder = new BCryptPasswordEncoder();

    public UserAccountService(UserAccountMapper userAccountMapper, UserProfileMapper userProfileMapper) {
        this.userAccountMapper = userAccountMapper;
        this.userProfileMapper = userProfileMapper;
    }

    /**
     * 账号密码注册，成功后同步初始化一条空身体档案。
     *
     * @return 新建账号（含生成的 id）
     */
    @Transactional
    public UserAccount register(String username, String rawPassword) {
        if (StrUtil.isBlank(username) || StrUtil.isBlank(rawPassword)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "用户名和密码不能为空");
        }
        if (userAccountMapper.selectByUsername(username) != null) {
            throw new BizException(ErrorCode.USERNAME_EXISTS);
        }
        UserAccount account = new UserAccount();
        account.setUsername(username);
        account.setPasswordHash(passwordEncoder.encode(rawPassword));
        account.setRole(UserRole.USER.name());
        userAccountMapper.insert(account);
        initProfile(account.getId());
        log.info("注册账号成功: userId={}, username={}", account.getId(), username);
        return account;
    }

    /**
     * 账号密码登录校验。
     *
     * @return 校验通过的账号；用户名不存在或密码不匹配时抛异常
     */
    public UserAccount loginByUsername(String username, String rawPassword) {
        if (StrUtil.isBlank(username) || StrUtil.isBlank(rawPassword)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "用户名和密码不能为空");
        }
        UserAccount account = userAccountMapper.selectByUsername(username);
        if (account == null || StrUtil.isBlank(account.getPasswordHash())
                || !passwordEncoder.matches(rawPassword, account.getPasswordHash())) {
            // 不区分“用户不存在”与“密码错误”，避免账号枚举
            throw new BizException(ErrorCode.LOGIN_FAILED);
        }
        return account;
    }

    /** 按 id 查询账号，不存在抛 NOT_FOUND。 */
    public UserAccount getAccount(Long userId) {
        if (userId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "userId 不能为空");
        }
        UserAccount account = userAccountMapper.selectById(userId);
        if (account == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "用户不存在: " + userId);
        }
        return account;
    }

    /**
     * 微信 openid 登录；首次登录（openid 未注册）时按 autoCreate 决定是否自动建号建档。
     *
     * @param openid     微信 openid，必填
     * @param unionid    微信 unionid，可空
     * @param autoCreate 首登是否允许建号（跟随自助注册开关），关闭时新 openid 返回 403
     * @return 登录账号
     */
    @Transactional
    public UserAccount loginByWechat(String openid, String unionid, boolean autoCreate) {
        if (StrUtil.isBlank(openid)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "微信 openid 不能为空");
        }
        UserAccount existing = userAccountMapper.selectByWechatOpenid(openid);
        if (existing != null) {
            return existing;
        }
        if (!autoCreate) {
            throw new BizException(ErrorCode.FORBIDDEN, "当前已关闭自助注册，请联系管理员开通账号");
        }
        UserAccount account = new UserAccount();
        account.setWechatOpenid(openid);
        account.setWechatUnionid(unionid);
        account.setRole(UserRole.USER.name());
        userAccountMapper.insert(account);
        initProfile(account.getId());
        log.info("微信首次登录，自动建号: userId={}, openid={}", account.getId(), openid);
        return account;
    }

    /**
     * 查询用户档案。
     *
     * @return 档案，不存在返回 null
     */
    public UserProfile getProfile(Long userId) {
        if (userId == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "userId 不能为空");
        }
        return userProfileMapper.selectByUserId(userId);
    }

    /**
     * 新增或更新用户档案：按 userId 幂等，已存在则动态更新非空字段，否则新增。
     *
     * @param profile 待保存档案，必须包含 userId
     * @return 保存后的最新档案
     */
    @Transactional
    public UserProfile saveProfile(UserProfile profile) {
        if (profile == null || profile.getUserId() == null) {
            throw new BizException(ErrorCode.BAD_REQUEST, "档案必须包含 userId");
        }
        Long userId = profile.getUserId();
        // 默认操作人为本人，调用方可显式覆盖 createdBy/updatedBy
        if (profile.getUpdatedBy() == null) {
            profile.setUpdatedBy(userId);
        }
        UserProfile existing = userProfileMapper.selectByUserId(userId);
        if (existing == null) {
            if (profile.getCreatedBy() == null) {
                profile.setCreatedBy(userId);
            }
            profile.setId(null);
            userProfileMapper.insert(profile);
        }
        else {
            userProfileMapper.updateByUserId(profile);
        }
        return userProfileMapper.selectByUserId(userId);
    }

    /** 注册/首登时初始化一条空档案，保证档案查询非空、后续可增量更新。 */
    private void initProfile(Long userId) {
        UserProfile profile = new UserProfile();
        profile.setUserId(userId);
        profile.setHasInjury(Boolean.FALSE);
        profile.setCreatedBy(userId);
        profile.setUpdatedBy(userId);
        userProfileMapper.insert(profile);
    }

    /**
     * 判定用户档案是否“未填写”（首次）：按 userId 查询，关键字段（身高/体重/目标）全为空视为未建档。
     * 注册时初始化的空档案即为“未填写”。
     */
    public boolean isProfileIncomplete(Long userId) {
        if (userId == null) {
            return true;
        }
        UserProfile p = userProfileMapper.selectByUserId(userId);
        if (p == null) {
            return true;
        }
        return p.getHeightCm() == null && p.getCurrentWeightKg() == null && p.getFitnessGoal() == null;
    }

    /**
     * 构建注入系统提示词的“建档上下文”：
     * <ul>
     *   <li>首次（档案未填） → 返回新用户引导语，提示逐步询问并调用工具保存；</li>
     *   <li>已有档案 → 返回档案摘要，提示结合个性化并可增量更新；</li>
     *   <li>未登录 → 返回空串。</li>
     * </ul>
     */
    public String buildOnboardingContext(Long userId) {
        if (userId == null) {
            return "";
        }
        if (isProfileIncomplete(userId)) {
            return """

                    【新用户建档引导】这是该用户首次咨询。请在给出专业方案前，友好、逐项地了解以下关键信息：
                    性别、身高(cm)、当前体重(kg)、目标体重、健身目标(增肌/减脂/塑形)、训练经验(新手/中级/高级)、
                    每周可训练天数、是否有伤病(如有请说明部位)。可以一次问几个、分批收集。
                    每当收集到部分信息，就调用 save_user_profile 工具保存（支持多次增量更新）。
                    """;
        }
        UserProfile p = userProfileMapper.selectByUserId(userId);
        // 档案字段源头是用户聊天内容（经 save_user_profile 落库），属于可持久化的注入载体，
        // 因此包成 <user_profile> 数据块与外层指令隔开，只让下面的引导语保持指令身份
        return "\n\n【已有用户档案】" + PromptSanitizer.profileBlock(profileSummary(p))
                + "请结合以上档案给出个性化建议；若用户透露了新的或变更的信息，调用 save_user_profile 工具更新。";
    }

    /**
     * 纯档案事实摘要（无聊天专用指令），供计划生成等无交互结构化调用注入；
     * 档案不存在或未填写时返回空串。
     */
    public String buildProfileFacts(Long userId) {
        if (userId == null) {
            return "";
        }
        UserProfile p = userProfileMapper.selectByUserId(userId);
        if (p == null || isProfileIncomplete(userId)) {
            return "";
        }
        // 与 buildOnboardingContext 同理：档案按数据处理，不占有指令位置
        return PromptSanitizer.profileBlock(profileSummary(p));
    }

    /** 拼接非空字段的档案摘要，供提示词注入。 */
    private String profileSummary(UserProfile p) {
        if (p == null) {
            return "暂无档案。";
        }
        StringBuilder sb = new StringBuilder();
        if (p.getGender() != null) {
            sb.append("性别=").append(switch (p.getGender()) {
                case 1 -> "男";
                case 2 -> "女";
                default -> "未知";
            }).append("；");
        }
        if (p.getHeightCm() != null) {
            sb.append("身高=").append(p.getHeightCm()).append("cm；");
        }
        if (p.getCurrentWeightKg() != null) {
            sb.append("当前体重=").append(p.getCurrentWeightKg()).append("kg；");
        }
        if (p.getTargetWeightKg() != null) {
            sb.append("目标体重=").append(p.getTargetWeightKg()).append("kg；");
        }
        if (StrUtil.isNotBlank(p.getFitnessGoal())) {
            sb.append("目标=").append(p.getFitnessGoal()).append("；");
        }
        if (StrUtil.isNotBlank(p.getTrainingExperience())) {
            sb.append("经验=").append(p.getTrainingExperience()).append("；");
        }
        if (p.getWeeklyTrainingDays() != null) {
            sb.append("每周训练=").append(p.getWeeklyTrainingDays()).append("天；");
        }
        if (Boolean.TRUE.equals(p.getHasInjury())) {
            sb.append("有伤病");
            if (StrUtil.isNotBlank(p.getInjuryDesc())) {
                sb.append("(").append(p.getInjuryDesc()).append(")");
            }
            sb.append("；");
        }
        if (StrUtil.isNotBlank(p.getDietaryRestrictions())) {
            sb.append("饮食禁忌=").append(p.getDietaryRestrictions()).append("；");
        }
        return sb.isEmpty() ? "暂无详细档案。" : sb.toString();
    }
}
