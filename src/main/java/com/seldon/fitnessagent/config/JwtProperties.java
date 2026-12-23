package com.seldon.fitnessagent.config;

import com.seldon.fitnessagent.model.enums.UserRole;
import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * JWT 配置。对应 application.yml 的 jwt.* 。
 *
 * @author lyx-anning
 */
@Data
@Component
@ConfigurationProperties(prefix = "jwt")
public class JwtProperties {

    /** 签名密钥，HS256 要求 UTF-8 字节长度 >= 32。 */
    private String secret;

    /** 过期时间（分钟）。 */
    private long expireMinutes = 120;

    /** 签发者。 */
    private String issuer = "li-fitness-agent";

    /** 是否启用 JWT 鉴权。false 时拦截器跳过令牌校验，直接注入下方默认用户（仅用于本地测试）。 */
    private boolean enabled = true;

    /** 本地测试默认用户 id。 */
    private Long defaultUserId = 1L;

    /** 本地测试默认用户名。 */
    private String defaultUsername = "local";

    /** 本地测试默认角色，设为 ADMIN 可一并放行管理端接口。 */
    private String defaultRole = UserRole.ADMIN.name();
}
