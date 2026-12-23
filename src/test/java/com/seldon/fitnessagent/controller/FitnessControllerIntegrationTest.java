package com.seldon.fitnessagent.controller;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.seldon.fitnessagent.service.ChatConversationService;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.context.TestPropertySource;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * FitnessController 全流程集成测试：启动完整 Spring 容器，真实经过
 * 鉴权拦截器（local 下 jwt.enabled=false，注入默认用户 32）→ Controller →
 * ChatConversationService → FitCoach → ChatClient → 记忆/RAG advisor → 数据库，
 * 仅将 ChatModel mock 成固定回复，避免真实大模型调用（省时、省 token、结果确定）。
 *
 * <p>运行前置：本地 Postgres 已启动且 schema 已执行，存在 user_account id=32。
 *
 * @author lyx-anning
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("local")
@TestPropertySource(properties = {
        "rag.auto-index-on-startup=false",
        // 本组用例不带 Authorization（依赖拦截器注入默认用户），故钉住 jwt.enabled，
        // 避免本地为联调鉴权而把 application-local.yml 改成 true 时这里整组 401
        "jwt.enabled=false"
})
class FitnessControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ChatConversationService chatConversationService;

    /** 替换容器里唯一的 ChatModel bean：FitCoach 的 ChatClient 会用它构建。 */
    @MockBean
    private ChatModel dashscopeChatModel;

    private static final String MOCK_REPLY = "你好，我是你的健身教练（模拟回复）";

    private ChatResponse responseWith(String text) {
        return new ChatResponse(List.of(new Generation(new AssistantMessage(text))));
    }

    /** 打桩：call 返回固定回复，stream 返回两个分块。lenient 避免未用分支报 UnnecessaryStubbing。 */
    private void stubModel() {
        lenient().when(dashscopeChatModel.call(any(Prompt.class))).thenReturn(responseWith(MOCK_REPLY));
        lenient().when(dashscopeChatModel.stream(any(Prompt.class)))
                .thenReturn(Flux.just(responseWith("你好，"), responseWith("我是模拟回复")));
    }

    @Test
    @DisplayName("syncChat 全流程：新建会话 → 真实落库 → mock 回复回传")
    void syncChatFullFlowCreatesConversation() throws Exception {
        stubModel();
        String message = "我想减脂，怎么安排训练";

        MvcResult result = mockMvc.perform(get("/ai/syncChat")
                        .param("message", message))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.code").value(200))
                .andExpect(jsonPath("$.data.conversationId").isNotEmpty())
                .andReturn();

        JsonNode data = objectMapper.readTree(result.getResponse().getContentAsString()).path("data");
        String cid = data.path("conversationId").asText();

        // 回复来自被 mock 的模型，验证整条链路（含 ChatClient/advisor）把文本透传回来
        assertThat(data.path("reply").asText()).isEqualTo(MOCK_REPLY);
        // 会话确实以默认用户 32 落库（验证拦截器注入的 userId 贯穿到了持久层）
        boolean owned = chatConversationService.listConversations(32L).stream()
                .anyMatch(c -> c.conversationId().equals(cid));
        assertThat(owned).as("会话应归属于默认用户 32").isTrue();
    }

    @Test
    @DisplayName("syncChat 复用已有 conversationId：不新建，直接续聊")
    void syncChatReusesExistingConversation() throws Exception {
        stubModel();
        // 先建一个会话
        MvcResult first = mockMvc.perform(get("/ai/syncChat").param("message", "第一轮"))
                .andExpect(status().isOk())
                .andReturn();
        String cid = objectMapper.readTree(first.getResponse().getContentAsString())
                .path("data").path("conversationId").asText();

        // 带同一 cid 再问，conversationId 应保持不变
        mockMvc.perform(get("/ai/syncChat")
                        .param("message", "第二轮")
                        .param("conversationId", cid))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.data.conversationId").value(cid))
                .andExpect(jsonPath("$.data.reply").value(MOCK_REPLY));
    }

    @Test
    @DisplayName("SSE 流式：首包 event:meta 带 cid，data 为 mock 分块")
    void streamChatEmitsMetaAndChunks() throws Exception {
        stubModel();
        MvcResult mvcResult = mockMvc.perform(get("/ai/fitness/chat/sse")
                        .param("message", "增肌计划"))
                .andExpect(status().isOk())
                .andReturn();

        // 异步 Flux 需等待完成后取响应体；SSE 的 content-type 不带 charset，
        // 必须显式按 UTF-8 解码，否则中文分块会按 ISO-8859-1 解成乱码。
        mvcResult.getAsyncResult(5000);
        String body = mvcResult.getResponse().getContentAsString(java.nio.charset.StandardCharsets.UTF_8);

        assertThat(body).contains("event:meta");
        assertThat(body).contains("你好，");
        assertThat(body).contains("我是模拟回复");
    }
}
