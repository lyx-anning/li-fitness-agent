package com.seldon.fitnessagent.mock;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * Mock 模型装配：当 {@code llm.mock.enabled=true} 时，用 {@link MockChatModel} 顶替真实的
 * DashScope 聊天模型（bean 名沿用 {@code dashscopeChatModel}，让现有按名注入无需改动）。
 * <p>需配合 profile {@code mock}（见 application-mock.yml）排除 DashScopeChatAutoConfiguration，
 * 否则容器里会同时存在两个 ChatModel。
 *
 * @author lyx-anning
 */
@Configuration
@ConditionalOnProperty(name = "llm.mock.enabled", havingValue = "true")
public class MockChatModelConfig {

    @Bean
    public ChatModel dashscopeChatModel(
            @Value("${llm.mock.script:answer}") String script,
            @Value("${llm.mock.stream-chunk-delay-ms:60}") long streamChunkDelayMs) {
        return new MockChatModel(MockChatModel.Script.from(script), streamChunkDelayMs);
    }
}
