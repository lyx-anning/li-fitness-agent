package com.seldon.fitnessagent.advisor;

import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.service.TokenQuotaService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClientMessageAggregator;
import org.springframework.ai.chat.client.ChatClientRequest;
import org.springframework.ai.chat.client.ChatClientResponse;
import org.springframework.ai.chat.client.advisor.api.CallAdvisor;
import org.springframework.ai.chat.client.advisor.api.CallAdvisorChain;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisor;
import org.springframework.ai.chat.client.advisor.api.StreamAdvisorChain;
import org.springframework.ai.chat.metadata.Usage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * Token 配额 Advisor：对话调用前校验当日额度（超限抛 429），调用后从响应 usage 累加用量。
 *
 * <p>userId 解析优先取 advisor 上下文参数 {@link #CTX_USER_ID}（智能体异步线程场景由调用方显式传入），
 * 回退当前线程 {@link UserContext}（问答同步链路）。
 *
 * @author lyx-anning
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class TokenUsageAdvisor implements CallAdvisor, StreamAdvisor {

    /** 通过 ChatClient advisors 上下文传递 userId 的键（智能体线程 ThreadLocal 不可用时使用）。 */
    public static final String CTX_USER_ID = "quotaUserId";

    /**
     * 上下文参数：为 true 时只记账、不校验配额。
     *
     * <p>给会话摘要这类后台链路用：它们不是用户直接等待的响应，超限时报错只会
     * 让会话记忆退化成“无摘要”，反而比多烧那点 token 更伤；但花费必须记下来。
     */
    public static final String CTX_RECORD_ONLY = "tokenUsageRecordOnly";

    private final TokenQuotaService quotaService;

    @Override
    public String getName() {
        return this.getClass().getSimpleName();
    }

    @Override
    public int getOrder() {
        return 100;
    }

    @Override
    public ChatClientResponse adviseCall(ChatClientRequest request, CallAdvisorChain chain) {
        Long userId = resolveUserId(request);
        if (!isRecordOnly(request)) {
            quotaService.checkOrThrow(userId);
        }
        ChatClientResponse response = chain.nextCall(request);
        quotaService.record(userId, extractUsage(request, response));
        return response;
    }

    @Override
    public Flux<ChatClientResponse> adviseStream(ChatClientRequest request, StreamAdvisorChain chain) {
        // 组装期在请求线程执行，可安全解析 userId 并闭包捕获，供异步聚合回调记账
        Long userId = resolveUserId(request);
        if (!isRecordOnly(request)) {
            quotaService.checkOrThrow(userId);
        }
        Flux<ChatClientResponse> flux = chain.nextStream(request);
        return new ChatClientMessageAggregator()
                .aggregateChatClientResponse(flux, response -> quotaService.record(userId, extractUsage(request, response)));
    }

    /**
     * 从请求上下文解析 userId。
     * @param request
     * @return
     */
    private static Long resolveUserId(ChatClientRequest request) {
        Map<String, Object> context = request.context();
        if (context != null) {
            Object v = context.get(CTX_USER_ID);
            if (v instanceof Number n) {
                return n.longValue();
            }
        }
        return UserContext.userId();
    }

    /** 调用方是否要求“只记账不拦”；上下文缺失或非 Boolean 均按需要校验处理。 */
    private static boolean isRecordOnly(ChatClientRequest request) {
        Map<String, Object> context = request == null ? null : request.context();
        return context != null && Boolean.TRUE.equals(context.get(CTX_RECORD_ONLY));
    }

    /**
     * 从响应中提取本次调用的模型名与输入/输出分粒度用量。
     *
     * <p>模型名优先取响应 metadata（服务端回报，工具调用改写 options 时也不会记错），
     * 取不到再退到请求 options，两者都空才落 unknown。
     *
     * @param request
     * @param response
     * @return
     */
    private static TokenQuotaService.UsageDetail extractUsage(ChatClientRequest request, ChatClientResponse response) {
        ChatResponse chatResponse = response == null ? null : response.chatResponse();
        if (chatResponse == null || chatResponse.getMetadata() == null) {
            return new TokenQuotaService.UsageDetail(resolveModel(request, null), 0L, null, null);
        }
        Usage usage = chatResponse.getMetadata().getUsage();
        if (usage == null) {
            return new TokenQuotaService.UsageDetail(resolveModel(request, chatResponse.getMetadata().getModel()), 0L, null, null);
        }
        Integer prompt = usage.getPromptTokens();
        Integer completion = usage.getCompletionTokens();
        Integer total = usage.getTotalTokens();
        long sum = (prompt == null ? 0L : prompt) + (completion == null ? 0L : completion);
        // total 优先（部分端口的 total 含思考 token 而 prompt+completion 不含），为 0 时再用分项求和
        long tokens = total != null && total > 0 ? total : sum;
        return new TokenQuotaService.UsageDetail(
                resolveModel(request, chatResponse.getMetadata().getModel()),
                tokens,
                // 分项全空时保持 null，不写 0：成本换算把 0 当成“没消耗”而非“未统计”
                prompt == null || prompt <= 0 ? null : prompt.longValue(),
                completion == null || completion <= 0 ? null : completion.longValue());
    }

    /**
     * 解析模型名：响应 metadata &gt; 请求 options &gt; {@link TokenQuotaService#MODEL_UNKNOWN}。
     *
     * @param request
     * @param fromMetadata 响应里回报的模型名，可为 null
     * @return
     */
    private static String resolveModel(ChatClientRequest request, String fromMetadata) {
        if (fromMetadata != null && !fromMetadata.isBlank()) {
            return fromMetadata;
        }
        if (request != null && request.prompt() != null && request.prompt().getOptions() != null) {
            String model = request.prompt().getOptions().getModel();
            if (model != null && !model.isBlank()) {
                return model;
            }
        }
        return TokenQuotaService.MODEL_UNKNOWN;
    }
}
