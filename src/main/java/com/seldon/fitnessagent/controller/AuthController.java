package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.model.UserAccount;
import com.seldon.fitnessagent.service.CaptchaService;
import com.seldon.fitnessagent.service.JwtService;
import com.seldon.fitnessagent.service.UserAccountService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.media.Schema;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import jakarta.servlet.http.HttpServletRequest;
import lombok.Data;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 认证接口：注册、账号密码登录、微信登录，成功后签发 JWT。
 *
 * <p>仅负责“身份认证/发令牌”；当前用户信息与档案查询维护在 {@code UserController}。
 * <p>响应统一用 {@link Result} 包装；UserAccount 的 passwordHash 已 @JsonIgnore，不外泄。
 * <p>本控制器下所有接口均为白名单，无需携带令牌。
 *
 * @author lyx-anning
 */
@Tag(name = "认证鉴权", description = "注册、账号密码登录、微信登录，成功后签发 JWT；本组接口均为白名单，无需携带令牌")
@RestController
@RequestMapping("/auth")
public class AuthController {

    @Resource
    private UserAccountService userAccountService;

    @Resource
    private JwtService jwtService;

    @Resource
    private CaptchaService captchaService;

    /** 自助注册开关：生产默认关闭（见 application-prod.yml），只允许预置账号登录 */
    @Value("${auth.register-enabled:true}")
    private boolean registerEnabled;

    /** 获取图形验证码（白名单，受 /auth/** IP 令牌桶保护）。开关关闭时前端可跳过。 */
    @Operation(summary = "获取图形验证码", description = "返回 captchaId 与 base64 PNG（data URL 可直接作 img src）；一次性使用，有效期见 auth.captcha.ttl-seconds")
    @GetMapping("/captcha")
    public Result<CaptchaService.CaptchaImage> captcha() {
        return Result.ok(captchaService.generate());
    }

    /** 账号密码注册，成功直接返回令牌（免二次登录）。开关关闭时 403；验证码开启时必带。 */
    @Operation(summary = "账号密码注册", description = "注册成功直接返回令牌，免二次登录；生产环境默认关闭；验证码开启时必带 captchaId/captchaCode")
    @PostMapping("/register")
    public Result<LoginResponse> register(@RequestBody RegisterRequest request, HttpServletRequest httpRequest) {
        requireRegisterOpen();
        if (captchaService.isEnabled()) {
            // 注册不设失败计数维度（无历史可统计），直接强制验码；未传码回 428 引导取码
            if (!StringUtils.hasText(request.getCaptchaId()) || !StringUtils.hasText(request.getCaptchaCode())) {
                throw new BizException(ErrorCode.CAPTCHA_REQUIRED);
            }
            requireCaptchaPassed(request.getCaptchaId(), request.getCaptchaCode(), null);
        }
        UserAccount account = userAccountService.register(request.getUsername(), request.getPassword());
        return Result.ok(issueToken(account));
    }

    /** 账号密码登录校验，通过返回令牌。同 用户名+IP 连续失败达阈值后需带验证码（428）。 */
    @Operation(summary = "账号密码登录", description = "校验通过返回 JWT 令牌；失败次数达阈值后需携带验证码，否则返回 428 CAPTCHA_REQUIRED")
    @PostMapping("/login")
    public Result<LoginResponse> login(@RequestBody LoginRequest request, HttpServletRequest httpRequest) {
        String failKey = CaptchaService.failureKey(request.getUsername(), clientIp(httpRequest));
        if (captchaService.isEnabled() && captchaService.isRequired(failKey)) {
            if (!StringUtils.hasText(request.getCaptchaId()) || !StringUtils.hasText(request.getCaptchaCode())) {
                throw new BizException(ErrorCode.CAPTCHA_REQUIRED);
            }
            requireCaptchaPassed(request.getCaptchaId(), request.getCaptchaCode(), failKey);
        }
        UserAccount account;
        try {
            account = userAccountService.loginByUsername(request.getUsername(), request.getPassword());
        } catch (BizException e) {
            // 仅密码错误计入爆破计数；参数类错误不计
            if (e.getCode() == ErrorCode.LOGIN_FAILED.getCode()) {
                captchaService.recordFailure(failKey);
            }
            throw e;
        }
        captchaService.clearFailures(failKey);
        return Result.ok(issueToken(account));
    }

    /** 验码并消费；失败时记一次爆破计数（failKey 非空时）。 */
    private void requireCaptchaPassed(String captchaId, String captchaCode, String failKey) {
        if (!captchaService.verify(captchaId, captchaCode)) {
            if (failKey != null) {
                captchaService.recordFailure(failKey);
            }
            throw new BizException(ErrorCode.CAPTCHA_INVALID);
        }
    }

    /** 微信 openid 登录，首次登录自动建号建档，返回令牌。建号等同注册，受同一开关控制。 */
    @Operation(summary = "微信登录", description = "openid 登录，首次自动建号建档并返回令牌；注册开关关闭时仅允许已存在账号")
    @PostMapping("/wechat/login")
    public Result<LoginResponse> wechatLogin(@RequestBody WechatLoginRequest request) {
        UserAccount account = userAccountService.loginByWechat(
                request.getOpenid(), request.getUnionid(), registerEnabled);
        return Result.ok(issueToken(account));
    }

    private void requireRegisterOpen() {
        if (!registerEnabled) {
            throw new BizException(ErrorCode.FORBIDDEN, "当前已关闭自助注册，请联系管理员开通账号");
        }
    }

    private LoginResponse issueToken(UserAccount account) {
        String token = jwtService.generateToken(account.getId(), account.getUsername(), account.getRole());
        return new LoginResponse(token, account);
    }

    /** 取客户端 IP：Nginx 反代下优先 X-Forwarded-For 首个地址（与限流器同逻辑）。 */
    private static String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (StringUtils.hasText(forwarded)) {
            int comma = forwarded.indexOf(',');
            return (comma > 0 ? forwarded.substring(0, comma) : forwarded).trim();
        }
        String real = request.getHeader("X-Real-IP");
        return StringUtils.hasText(real) ? real.trim() : request.getRemoteAddr();
    }

    @Data
    @Schema(description = "注册请求")
    public static class RegisterRequest {
        @Schema(description = "用户名", example = "localtest")
        private String username;
        @Schema(description = "密码", example = "Test123456")
        private String password;
        @Schema(description = "验证码 id（auth.captcha.enabled=true 时必传）")
        private String captchaId;
        @Schema(description = "验证码文本（auth.captcha.enabled=true 时必传）")
        private String captchaCode;
    }

    @Data
    @Schema(description = "登录请求")
    public static class LoginRequest {
        @Schema(description = "用户名", example = "localtest")
        private String username;
        @Schema(description = "密码", example = "Test123456")
        private String password;
        @Schema(description = "验证码 id（失败次数达阈值后必传）")
        private String captchaId;
        @Schema(description = "验证码文本（失败次数达阈值后必传）")
        private String captchaCode;
    }

    @Data
    @Schema(description = "微信登录请求")
    public static class WechatLoginRequest {
        @Schema(description = "微信 openid")
        private String openid;
        @Schema(description = "微信 unionid，可选")
        private String unionid;
    }

    /** 登录/注册成功响应：JWT + 用户信息。 */
    public record LoginResponse(String token, String tokenType, UserAccount user) {
        public LoginResponse(String token, UserAccount user) {
            this(token, "Bearer", user);
        }
    }
}
