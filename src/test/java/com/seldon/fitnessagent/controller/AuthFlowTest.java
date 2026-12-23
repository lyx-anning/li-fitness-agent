package com.seldon.fitnessagent.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.seldon.fitnessagent.mapper.UserAccountMapper;
import com.seldon.fitnessagent.model.UserAccount;
import com.seldon.fitnessagent.model.enums.UserRole;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * 鉴权流程集成测试：覆盖注册/登录/JWT签发/拦截器保护/角色校验。
 *
 * <p>运行前置：本地 Postgres 已启动且 schema.sql 已执行。
 *
 * @author lyx-anning
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@Transactional
@TestPropertySource(properties = {
        "rag.auto-index-on-startup=false",
        // 鉴权流程用例连发请求会碰 IP 令牌桶（容量 10），限流本身另有专项验证，这里关闭
        "ratelimit.enabled=false",
        // 验证码开关不依赖本地 yml（联调时可能被手动打开），测试环境固定关闭
        "auth.captcha.enabled=false"
})
class AuthFlowTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserAccountMapper userAccountMapper;

    @MockBean
    private com.seldon.fitnessagent.rag.FitnessRagIndexService fitnessRagIndexService;

    private static final String TEST_USERNAME = "test_auth_user";
    private static final String TEST_PASSWORD = "Test@123456";

    // ========== 辅助方法 ==========

    /** 注册并返回 token。 */
    private String registerAndGetToken(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(new LoginParams(username, password));
        MvcResult result = mockMvc.perform(post("/auth/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.path("data").path("token").asText();
    }

    /** 登录并返回 token。 */
    private String loginAndGetToken(String username, String password) throws Exception {
        String body = objectMapper.writeValueAsString(new LoginParams(username, password));
        MvcResult result = mockMvc.perform(post("/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(body))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.token").isNotEmpty())
                .andReturn();
        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        return json.path("data").path("token").asText();
    }

    // ========== 辅助方法（略去无效占位） ==========

    record LoginParams(String username, String password) {}

    // ========== AuthController 测试 ==========

    @Nested
    @DisplayName("注册接口 POST /auth/register")
    class RegisterTests {

        @Test
        @DisplayName("注册成功 → 200 + token + userId")
        void registerSuccess() throws Exception {
            String body = objectMapper.writeValueAsString(new LoginParams("new_user_" + System.nanoTime(), "P@ss1234"));
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.token").isNotEmpty())
                    .andExpect(jsonPath("$.data.tokenType").value("Bearer"))
                    .andExpect(jsonPath("$.data.user.username").isNotEmpty())
                    .andExpect(jsonPath("$.data.user.passwordHash").doesNotExist());
        }

        @Test
        @DisplayName("重复用户名 → 409")
        void duplicateUsername() throws Exception {
            String uname = "dup_user_" + System.nanoTime();
            registerAndGetToken(uname, TEST_PASSWORD);
            // 再注册同名
            String body = objectMapper.writeValueAsString(new LoginParams(uname, TEST_PASSWORD));
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isConflict())
                    .andExpect(jsonPath("$.code").value(409));
        }

        @Test
        @DisplayName("空用户名/密码 → 400")
        void emptyParams() throws Exception {
            String body = objectMapper.writeValueAsString(new LoginParams("", ""));
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.code").value(400));
        }
    }

    @Nested
    @DisplayName("登录接口 POST /api/auth/login")
    class LoginTests {

        @BeforeEach
        void setup() throws Exception {
            registerAndGetToken(TEST_USERNAME, TEST_PASSWORD);
        }
        
        @Test
        @DisplayName("正确凭据 → 200 + token")
        void loginSuccess() throws Exception {
            String body = objectMapper.writeValueAsString(new LoginParams(TEST_USERNAME, TEST_PASSWORD));
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.data.token").isNotEmpty());
        }
        
        @Test
        @DisplayName("错误密码 → 401 LOGIN_FAILED")
        void wrongPassword() throws Exception {
            String body = objectMapper.writeValueAsString(new LoginParams(TEST_USERNAME, "wrong_pass"));
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));
        }
        
        @Test
        @DisplayName("不存在的用户 → 401（防枚举）")
        void nonExistUser() throws Exception {
            String body = objectMapper.writeValueAsString(new LoginParams("no_such_user_xyz", "any"));
            mockMvc.perform(post("/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));
        }
    }

    @Nested
    @DisplayName("微信登录 POST /auth/wechat/login")
    class WechatLoginTests {

        @Test
        @DisplayName("首次 openid 登录自动建号 → 200 + token")
        void wechatFirstLogin() throws Exception {
            String openid = "wx_openid_" + System.nanoTime();
            String body = objectMapper.writeValueAsString(java.util.Map.of("openid", openid, "unionid", "u_" + openid));
            mockMvc.perform(post("/auth/wechat/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.token").isNotEmpty());
        }
    }

    // ========== AuthInterceptor 保护测试 ==========

    @Nested
    @DisplayName("受保护接口 - 未登录 / Token 无效")
    class ProtectedEndpointTests {

        @BeforeEach
        void setup() throws Exception {
            registerAndGetToken(TEST_USERNAME, TEST_PASSWORD);
        }

        @Test
        @DisplayName("GET /api/user/me 无 Token → 401 TOKEN_MISSING")
        void accessMeWithoutToken() throws Exception {
            mockMvc.perform(get("/user/me"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));
        }

        @Test
        @DisplayName("GET /api/user/me 无效 Token → 401 TOKEN_INVALID")
        void accessMeWithInvalidToken() throws Exception {
            mockMvc.perform(get("/user/me")
                            .header("Authorization", "Bearer invalid.token.here"))
                    .andExpect(status().isUnauthorized())
                    .andExpect(jsonPath("$.code").value(401));
        }

        @Test
        @DisplayName("GET /api/user/me 有效 Token → 200 + 用户信息")
        void accessMeWithValidToken() throws Exception {
            String token = loginAndGetToken(TEST_USERNAME, TEST_PASSWORD);
            mockMvc.perform(get("/user/me")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200))
                    .andExpect(jsonPath("$.data.username").value(TEST_USERNAME));
        }

        @Test
        @DisplayName("GET /api/user/profile 有效 Token → 200")
        void accessProfileWithToken() throws Exception {
            String token = loginAndGetToken(TEST_USERNAME, TEST_PASSWORD);
            mockMvc.perform(get("/user/profile")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));
        }

        @Test
        @DisplayName("GET /api/ai/syncChat 无 Token → 401")
        void accessAiWithoutToken() throws Exception {
            mockMvc.perform(get("/ai/syncChat")
                            .param("message", "hello")
                            .param("chatId", "test123"))
                    .andExpect(status().isUnauthorized());
        }
    }

    // ========== AdminInterceptor 角色校验测试 ==========

    @Nested
    @DisplayName("管理接口 /rag/** - ADMIN 角色校验")
    class AdminOnlyTests {
    
        @Test
        @DisplayName("POST /rag/reindex 无 Token → 401")
        void reindexWithoutToken() throws Exception {
            mockMvc.perform(post("/rag/reindex"))
                    .andExpect(status().isUnauthorized());
        }
    
        @Test
        @DisplayName("POST /rag/reindex USER Token → 403 FORBIDDEN")
        void reindexAsNormalUser() throws Exception {
            String token = registerAndGetToken("normal_for_rag_" + System.nanoTime(), TEST_PASSWORD);
            mockMvc.perform(post("/rag/reindex")
                            .header("Authorization", "Bearer " + token))
                    .andExpect(status().isForbidden())
                    .andExpect(jsonPath("$.code").value(403))
                    .andExpect(jsonPath("$.message").value(containsString("管理员")));
        }
    
        @Test
        @DisplayName("POST /rag/reindex ADMIN Token → 非 AdminInterceptor 拦截")
        void reindexAsAdmin() throws Exception {
            String adminUser = "admin_rag_" + System.nanoTime();
            registerAndGetToken(adminUser, TEST_PASSWORD);
            String token = generateAdminToken(adminUser);
    
            MvcResult result = mockMvc.perform(post("/rag/reindex")
                            .header("Authorization", "Bearer " + token)
                            .param("force", "false"))
                    .andReturn();
    
            int status = result.getResponse().getStatus();
            String body = result.getResponse().getContentAsString();
            // AdminInterceptor 的 403 body 含有“仅管理员可访问此接口”，不应被它拦截
            boolean blockedByAdminInterceptor = status == 403 && body.contains("仅管理员可访问此接口");
            assert !blockedByAdminInterceptor : "ADMIN token 不应被 AdminInterceptor 拦截";
        }

        /** 直接签发一个 role=ADMIN 的 token，用于测试。 */
        private String generateAdminToken(String username) throws Exception {
            UserAccount account = userAccountMapper.selectByUsername(username);
            // 通过 JwtService 手动签发 ADMIN 角色 token
            var jwtService = getJwtService();
            return jwtService.generateToken(account.getId(), account.getUsername(), UserRole.ADMIN.name());
        }

        private com.seldon.fitnessagent.service.JwtService getJwtService() {
            // 通过 Spring ApplicationContext 获取
            return applicationContext.getBean(com.seldon.fitnessagent.service.JwtService.class);
        }

        @Autowired
        private org.springframework.context.ApplicationContext applicationContext;
    }

    // ========== 白名单放行测试 ==========

    @Nested
    @DisplayName("白名单 - 无需 Token 可访问")
    class WhitelistTests {

        @Test
        @DisplayName("POST /auth/register 无需 Token 正常通过")
        void registerIsPublic() throws Exception {
            String body = objectMapper.writeValueAsString(new LoginParams("public_check_" + System.nanoTime(), "Abc@1234"));
            mockMvc.perform(post("/auth/register")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content(body))
                    .andExpect(status().isOk())
                    .andExpect(jsonPath("$.code").value(200));
        }

        @Test
        @DisplayName("GET /health 无需 Token 正常访问")
        void healthIsPublic() throws Exception {
            mockMvc.perform(get("/health"))
                    .andExpect(status().isOk());
        }
    }
}
