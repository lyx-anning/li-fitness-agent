package com.seldon.fitnessagent.config;

import com.alibaba.cloud.ai.dashscope.api.DashScopeApi;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatModel;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.seldon.fitnessagent.advisor.TokenUsageAdvisor;
import com.seldon.fitnessagent.memory.ChatMemoryProperties;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * 摘要专用的 qwen-flash ChatClient。
 *
 * <p>这里不注册第二个 {@link ChatModel} Bean，避免和主对话的 DashScope
 * ChatModel 产生注入歧义；摘要服务只注入名为 summaryChatClient 的 ChatClient。
 *
 * <p>挂 {@link TokenUsageAdvisor} 是为了让摘要消耗进入 user_token_usage：qwen-flash
 * 不记账的话，“钱花在对话还是摘要上”永远算不出来。具体调用会带上
 * {@code tokenUsageRecordOnly=true}，只记账不拦配额（理由见该常量注释）。
 */
@Configuration
public class SummaryChatClientConfig {

    @Bean("summaryChatClient")
    public ChatClient summaryChatClient(
            @Value("${spring.ai.dashscope.api-key}") String apiKey,
            ChatMemoryProperties properties,
            TokenUsageAdvisor tokenUsageAdvisor) {

        String model = properties.getSummaryModel() == null || properties.getSummaryModel().isBlank()
                ? "qwen-flash"
                : properties.getSummaryModel();

        DashScopeApi dashScopeApi = DashScopeApi.builder()
                .apiKey(apiKey)
                .build();

        DashScopeChatOptions options = DashScopeChatOptions.builder()
                .withModel(model)
                .withTemperature(0.2)
                .withMaxToken(1000)
                .withEnableThinking(false)
                .build();

        ChatModel summaryModel = DashScopeChatModel.builder()
                .dashScopeApi(dashScopeApi)
                .defaultOptions(options)
                .build();

        return ChatClient.builder(summaryModel)
                .defaultAdvisors(tokenUsageAdvisor)
                .build();
    }
}
