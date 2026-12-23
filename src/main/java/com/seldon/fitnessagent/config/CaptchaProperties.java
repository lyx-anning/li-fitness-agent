package com.seldon.fitnessagent.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 登录/注册图形验证码配置（auth.captcha.*）。
 *
 * <p>登录渐进式：同一 用户名+IP 连续失败 {@code threshold} 次后必须带验证码；
 * 注册开启时始终要求验证码。生产默认开（application-prod.yml），本地默认关。
 *
 * @author lyx-anning
 */
@Data
@Component
@ConfigurationProperties(prefix = "auth.captcha")
public class CaptchaProperties {

    /** 总开关；关闭时登录/注册不校验验证码 */
    private boolean enabled = true;

    /** 登录失败达到该次数后开始强制验证码 */
    private int threshold = 5;

    /** 失败计数窗口（分钟），窗口内成功登录即清零 */
    private int windowMinutes = 15;

    /** 验证码有效期（秒），一次性使用 */
    private int ttlSeconds = 180;
}
