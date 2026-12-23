package com.seldon.fitnessagent.agent;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import com.alibaba.cloud.ai.dashscope.chat.DashScopeChatOptions;
import com.seldon.fitnessagent.advisor.TokenUsageAdvisor;
import com.seldon.fitnessagent.agent.model.AgentState;
import com.seldon.fitnessagent.common.PromptSanitizer;
import lombok.Data;
import lombok.EqualsAndHashCode;
import lombok.extern.slf4j.Slf4j;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.model.tool.ToolCallingChatOptions;
import org.springframework.ai.model.tool.ToolCallingManager;
import org.springframework.ai.model.tool.ToolExecutionResult;
import org.springframework.ai.tool.ToolCallback;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * ReAct 的工具调用实现：接管 DashScope 内部工具执行（internalToolExecutionEnabled=false），
 * 自己控制“think 拿工具请求 → act 手动执行 → 结果回填消息列表”的循环，
 * 使每步结果能被 BaseAgent 的 SSE 推送与循环保险（连续两步工具全无有效结果则强制收敛）观测到。
 *
 * <p>身份传递：userId 等运行时上下文走 toolContextMap 旁路注入（模型不可见、不跨线程依赖
 * ThreadLocal）；quotaUserId 显式传给 TokenUsageAdvisor 做异步线程下的每日 token 配额。
 *
 * @author lyx-anning
 * @title: ToolCallAgent
 * @date 2026/10/1416:17
 */
@EqualsAndHashCode(callSuper = true)
@Data
@Slf4j
public class ToolCallAgent extends ReActAgent {

    /**
     * 工具调用审计专用 logger（名称 tool.audit）：与流程日志分开，便于事后按名称 grep／
     * 单独配级别或落盘。只记字段不记全文（参数截 500、输出截 200 并单行化），
     * 单行化同时封住“工具输出里塞换行伪造日志行”的 log injection。
     */
    private static final Logger AUDIT = LoggerFactory.getLogger("tool.audit");

    /** 有外部副作用或外部输入的工具：审计标记 sensitive，方便排查“数据是否出过界” */
    private static final Set<String> SENSITIVE_TOOLS = Set.of(
            "sendEmail", "writeFile", "generatePDF", "Resource Download Tool",
            "Web Scraping Tool", "Web Search Tool", "save_user_profile");

    private final ToolCallback [] availableTools;

    private ToolCallingManager toolCallingManager;

    private ChatOptions chatOptions;

    private ChatResponse toolCallChatResponse;

    /** 工具执行上下文（如 userId），会随 chatOptions 传递给工具（异步安全，不依赖 ThreadLocal）。 */
    private Map<String, Object> toolContextMap;

    /** 连续“无有效结果”的工具调用步数，用于循环保险强制收敛（每次请求新建实例，自然归零）。 */
    private int consecutiveUnproductive = 0;

    /** 最近一轮模型输出的自然语言（可能与工具调用同帧产出），终止时作为最终回答透出。 */
    private String lastThought;

    /** 当前用户 id，供 TokenUsageAdvisor 在智能体异步线程下识别身份（ThreadLocal 不跨线程，需显式传递）。 */
    private Long quotaUserId;

    /** 禁用模型侧自动工具执行，开启联网搜索；工具循环由本类手动接管 */
    public ToolCallAgent(ToolCallback[] availableTools) {
        super();
        this.availableTools = availableTools;
        this.toolCallingManager = ToolCallingManager.builder().build();
        this.chatOptions = DashScopeChatOptions.builder().withInternalToolExecutionEnabled(false).withEnableSearch(true).build();
    }
    /**
     * 思考：携全量消息与可用工具调 LLM。无工具调用则置 FINISHED、透出文本回答并返回 false；
     * 有工具调用则暂存响应供 {@link #act()} 执行，返回 true。
     * LLM 调用异常降级为本轮错误文本（返回 false），不杀整次任务。
     */
    @Override
    public boolean think() {
        if (StrUtil.isNotBlank(getNextStepPrompt())) {
            getMessageList().add(new UserMessage(getNextStepPrompt()));
        }
        List<Message> messageList = getMessageList();
        Prompt prompt = new Prompt(messageList, chatOptions);
        try {
            ChatResponse chatResponse = getChatClient().prompt(prompt)
                    .system(getSystemPrompt())
                    .advisors(spec -> {
                        if (quotaUserId != null) {
                            spec.param(TokenUsageAdvisor.CTX_USER_ID, quotaUserId);
                        }
                    })
                    .toolCallbacks(availableTools)
                    .call()
                    .chatResponse();
            this.toolCallChatResponse = chatResponse;
            AssistantMessage assistantMessage = chatResponse.getResult().getOutput();
            String result = assistantMessage.getText();
            List<AssistantMessage.ToolCall> toolCalls = assistantMessage.getToolCalls();
            log.info("{}的思考:{}", getName(), result);
            // 记录模型本轮自然语言（可能与其工具调用同帧产出），供终止时透出最终回答
            if (StrUtil.isNotBlank(result)) {
                this.lastThought = result;
            }
            if (toolCalls.size() == 0) {
                getMessageList().add(assistantMessage);
                // 无工具调用 => 模型已给出本轮文本回复（如建档提问）；透出并结束本轮，等待用户下一轮输入
                setThoughtAnswer(result);
                setState(AgentState.FINISHED);
                return false;
            }
            log.info("{}调用了{}个工具",getName(),toolCalls.size());
            String toolCallInfo = toolCalls.stream()
                    .map(t -> String.format("，工具名称：%s，工具参数：%s", t.name(), t.arguments()))
                    .collect(Collectors.joining("\n"));
            log.info("工具调用信息：\n{}", toolCallInfo);
        } catch (Exception e) {
            log.error("{}思考过程报错:{}", getName(), e.getMessage());
            String err = "处理过程中报错" + e.getMessage();
            getMessageList().add(new AssistantMessage(err));
            setThoughtAnswer(err);
            return false;
        }
        return true;
    }

    /**
     * 行动：执行 think 暂存的工具调用，结果（含终止工具 doTerminate 的特殊处理：
     * 用 {@link #resolveFinalAnswer()} 透出最终回答并置 FINISHED）回填消息列表。
     * 同时推进循环保险计数：连续两步工具全部无有效结果则强制终止。
     */
    @Override
    public String act() {
        if (!toolCallChatResponse.hasToolCalls()) {
            return "没有工具调用";
        }
        // 将运行时上下文（userId 等）注入 chatOptions，executeToolCalls 会据此构建 ToolContext 传给工具
        if (toolContextMap != null && chatOptions instanceof ToolCallingChatOptions opts) {
            opts.setToolContext(toolContextMap);
        }
        Prompt prompt = new Prompt(getMessageList(),chatOptions);
        ToolExecutionResult toolExecutionResult = toolCallingManager.executeToolCalls(prompt, toolCallChatResponse);
        setMessageList(toolExecutionResult.conversationHistory());

        ToolResponseMessage toolResponseMessage = (ToolResponseMessage) CollUtil.getLast(toolExecutionResult.conversationHistory());
        auditToolCalls(toolResponseMessage);
        String result = toolResponseMessage.getResponses().stream().map(r -> String.format("工具名称：%s，工具输出：%s", r.name(), r.responseData()))
                .collect(Collectors.joining("\n"));
        boolean doTerminate = toolResponseMessage.getResponses().stream().anyMatch(r -> Objects.equals(r.name(), "doTerminate"));
        if (doTerminate) {
            setState(AgentState.FINISHED);
            // 终止时透出面向用户的最终回答：优先本轮自然语言，其次回溯消息里最近的助手文字，
            // 避免模型“裸调 doTerminate”时只把“任务结束”顶给前端、丢失结论
            String answer = resolveFinalAnswer();
            if (StrUtil.isNotBlank(answer)) {
                log.info("智能体最终回答:{}", answer);
                return answer;
            }
            // 全程无文字结论：给一句面向用户的兜底，不让“工具名称：doTerminate…”作为步骤出现在前端
            return "智能体已完成本轮处理，但没有生成文字结论，请补充更具体的问题或换个说法再试。";
        } else {
            // 循环保险：连续两步所有工具都返回空/失败结果，判定为无效打转，强制收敛终止，避免烧满 maxSteps
            boolean allUnproductive = toolResponseMessage.getResponses().stream()
                    .allMatch(r -> isUnproductive(r.responseData()));
            consecutiveUnproductive = allUnproductive ? consecutiveUnproductive + 1 : 0;
            if (consecutiveUnproductive >= 2) {
                setState(AgentState.FINISHED);
                log.warn("连续 {} 步工具调用均无有效结果，触发循环保险强制终止", consecutiveUnproductive);
            }
        }
        log.info(result);
        return result;
    }

    /**
     * 逐条输出工具调用审计：谁（userId/会话/步骤）、调了哪个工具、带了什么参数、是否敏感。
     * 参数从 think 暂存的模型工具请求里按 id 回查（工具响应本身不带参数）。
     * 审计失败不得影响业务流程，因此全部包在 try 内只记警告。
     */
    private void auditToolCalls(ToolResponseMessage toolResponseMessage) {
        try {
            Map<String, String> argsById = new HashMap<>();
            AssistantMessage output = toolCallChatResponse.getResult().getOutput();
            for (AssistantMessage.ToolCall tc : output.getToolCalls()) {
                argsById.put(tc.id(), tc.arguments());
            }
            for (ToolResponseMessage.ToolResponse r : toolResponseMessage.getResponses()) {
                String responseData = r.responseData() == null ? "" : r.responseData();
                AUDIT.info("agent={} convId={} userId={} step={} tool={} sensitive={} args={} resultLen={} resultHead={}",
                        getName(), getConversationId(), quotaUserId, getCurrentStep(), r.name(),
                        SENSITIVE_TOOLS.contains(r.name()),
                        PromptSanitizer.inline(argsById.getOrDefault(r.id(), ""), 500),
                        responseData.length(),
                        PromptSanitizer.inline(responseData, 200));
            }
        } catch (Exception e) {
            log.warn("工具调用审计日志写入失败:{}", e.getMessage());
        }
    }

    /** 终止时解析最终回答：优先本轮模型自然语言，否则回溯消息列表里最近一条有文字的助手回复。 */
    private String resolveFinalAnswer() {
        if (StrUtil.isNotBlank(lastThought)) {
            return lastThought;
        }
        List<Message> list = getMessageList();
        for (int i = list.size() - 1; i >= 0; i--) {
            if (list.get(i) instanceof AssistantMessage am && StrUtil.isNotBlank(am.getText())) {
                return am.getText();
            }
        }
        return null;
    }

    /** 判断单次工具输出是否为“无有效结果”（空、未命中、报错、失败），用于循环保险计数。 */
    private static boolean isUnproductive(String responseData) {
        if (StrUtil.isBlank(responseData)) {
            return true;
        }
        String lower = responseData.toLowerCase();
        return responseData.contains("未检索到") || responseData.contains("没有工具调用")
                || responseData.contains("失败") || lower.contains("error")
                || lower.contains("fail") || lower.contains("not found");
    }
}
