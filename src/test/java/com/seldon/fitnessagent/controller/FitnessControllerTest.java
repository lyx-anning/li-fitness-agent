package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.agent.FitManus;
import com.seldon.fitnessagent.app.FitCoach;
import com.seldon.fitnessagent.model.enums.UserRole;
import com.seldon.fitnessagent.common.LoginUser;
import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.service.ChatConversationService;
import com.seldon.fitnessagent.service.UserAccountService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.MockedConstruction;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.anyLong;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.mockConstruction;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * FitnessController 纯单元测试：mock 掉协作依赖，只验证控制器自身的编排逻辑
 * （会话解析、用户身份透传、结果封装、SSE 首包 meta、FitManus 构造与运行）。
 *
 * @author lyx-anning
 */
@ExtendWith(MockitoExtension.class)
class FitnessControllerTest {

    @Mock
    private FitCoach fitCoach;

    @Mock
    private ChatConversationService chatConversationService;

    @Mock
    private UserAccountService userAccountService;

    @Mock
    private ChatModel dashscopeChatModel;

    @Mock
    private ChatMemory chatMemory;

    private final ToolCallback[] allTools = new ToolCallback[0];

    private FitnessController controller;

    private static final Long USER_ID = 32L;
    private static final String CONV_ID = "conv-fixed-1";

    @BeforeEach
    void setUp() {
        controller = new FitnessController();
        ReflectionTestUtils.setField(controller, "fitCoach", fitCoach);
        ReflectionTestUtils.setField(controller, "allTools", allTools);
        ReflectionTestUtils.setField(controller, "dashscopeChatModel", dashscopeChatModel);
        ReflectionTestUtils.setField(controller, "chatMemory", chatMemory);
        ReflectionTestUtils.setField(controller, "userAccountService", userAccountService);
        ReflectionTestUtils.setField(controller, "chatConversationService", chatConversationService);
        // 模拟鉴权拦截器已写入登录态（控制器通过 UserContext ThreadLocal 读取 userId）
        UserContext.set(new LoginUser(USER_ID, "localtest", UserRole.USER.name()));
    }

    @AfterEach
    void tearDown() {
        UserContext.clear();
    }

    @Nested
    @DisplayName("GET /ai/syncChat 同步对话")
    class SyncChatTests {

        @Test
        @DisplayName("传入 conversationId → 透传用户与会话，返回 cid + reply")
        void syncChatWithExistingConversation() {
            when(chatConversationService.ensureOwnedConversation(CONV_ID, USER_ID, "你好"))
                    .thenReturn(CONV_ID);
            when(fitCoach.doChat("你好", CONV_ID, USER_ID)).thenReturn("我是你的健身教练");

            Result<FitnessController.SyncChatResult> result = controller.syncChat("你好", CONV_ID);

            assertThat(result.isSuccess()).isTrue();
            assertThat(result.getData().conversationId()).isEqualTo(CONV_ID);
            assertThat(result.getData().reply()).isEqualTo("我是你的健身教练");
            // 会话解析与对话都以当前登录用户 id 调用
            verify(chatConversationService).ensureOwnedConversation(CONV_ID, USER_ID, "你好");
            verify(fitCoach).doChat("你好", CONV_ID, USER_ID);
        }

        @Test
        @DisplayName("conversationId 为空 → 由 service 新建并回传新 cid")
        void syncChatCreatesConversationWhenBlank() {
            when(chatConversationService.ensureOwnedConversation(isNull(), eq(USER_ID), anyString()))
                    .thenReturn("brand-new-uuid");
            when(fitCoach.doChat(anyString(), eq("brand-new-uuid"), eq(USER_ID))).thenReturn("ok");

            Result<FitnessController.SyncChatResult> result = controller.syncChat("开始对话", null);

            assertThat(result.getData().conversationId()).isEqualTo("brand-new-uuid");
        }
    }

    @Nested
    @DisplayName("GET /ai/fitness/chat/sse 流式对话（Flux）")
    class StreamChatTests {

        @Test
        @DisplayName("首包 event:meta 携带 cid，其后为分块 data")
        void streamChatEmitsMetaThenChunks() {
            when(chatConversationService.ensureOwnedConversation(CONV_ID, USER_ID, "计划"))
                    .thenReturn(CONV_ID);
            when(fitCoach.doChatStream("计划", CONV_ID, USER_ID))
                    .thenReturn(Flux.just("增肌", "分三天"));

            List<ServerSentEvent<String>> events =
                    controller.streamChat("计划", CONV_ID).collectList().block();

            assertThat(events).hasSize(3);
            assertThat(events.get(0).event()).isEqualTo("meta");
            assertThat(events.get(0).data()).isEqualTo(CONV_ID);
            assertThat(events.get(1).data()).isEqualTo("增肌");
            assertThat(events.get(2).data()).isEqualTo("分三天");
        }
    }

    @Nested
    @DisplayName("GET /ai/streamChatWithSseEmitter 流式对话（SseEmitter）")
    class SseEmitterTests {

        @Test
        @DisplayName("返回非空 SseEmitter 并以当前用户订阅流")
        void streamChatWithSseEmitterReturnsEmitter() throws java.io.IOException {
            when(chatConversationService.ensureOwnedConversation(CONV_ID, USER_ID, "hi"))
                    .thenReturn(CONV_ID);
            when(fitCoach.doChatStream("hi", CONV_ID, USER_ID)).thenReturn(Flux.just("chunk"));

            SseEmitter emitter = controller.doChatWithSseEmitter("hi", CONV_ID);

            assertThat(emitter).isNotNull();
            verify(fitCoach).doChatStream("hi", CONV_ID, USER_ID);
        }
    }

    @Nested
    @DisplayName("GET /ai/manus/chat FitManus 自主任务")
    class ManusTests {

        @Test
        @DisplayName("以当前用户构建 FitManus 并运行 runWithSse")
        void manusChatBuildsAndRunsFitManus() {
            when(chatConversationService.ensureOwnedConversation(CONV_ID, USER_ID, "生成计划"))
                    .thenReturn(CONV_ID);
            when(userAccountService.buildOnboardingContext(USER_ID)).thenReturn("");

            try (MockedConstruction<FitManus> mocked = mockConstruction(FitManus.class,
                    (mock, context) -> when(mock.runWithSse(anyString())).thenReturn(new SseEmitter()))) {

                SseEmitter emitter = controller.doChatWithManus("生成计划", CONV_ID);

                assertThat(emitter).isNotNull();
                assertThat(mocked.constructed()).hasSize(1);
                verify(mocked.constructed().get(0)).runWithSse("生成计划");
            }
            verify(userAccountService).buildOnboardingContext(USER_ID);
        }

        @Test
        @DisplayName("userId 为空时不阻断（未登录场景由拦截器保证，这里验证透传 null 安全）")
        void manusChatWithNullUser() {
            UserContext.clear(); // currentUserId() -> null
            when(chatConversationService.ensureOwnedConversation(anyString(), isNull(), anyString()))
                    .thenReturn(CONV_ID);
            when(userAccountService.buildOnboardingContext(isNull())).thenReturn("");

            try (MockedConstruction<FitManus> mocked = mockConstruction(FitManus.class,
                    (mock, context) -> when(mock.runWithSse(anyString())).thenReturn(new SseEmitter()))) {

                SseEmitter emitter = controller.doChatWithManus("随便", CONV_ID);

                assertThat(emitter).isNotNull();
                assertThat(mocked.constructed()).hasSize(1);
            }
            verify(userAccountService).buildOnboardingContext(isNull());
        }
    }
}
