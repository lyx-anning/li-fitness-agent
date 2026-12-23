package com.seldon.fitnessagent.agent;

import cn.hutool.core.util.StrUtil;
import com.seldon.fitnessagent.agent.model.AgentState;
import lombok.Data;
import lombok.extern.slf4j.Slf4j;
import opennlp.tools.util.StringUtil;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicReference;

/**
 * 智能体抽象基类：定义“循环推进 step() + 会话记忆装载/落库 + SSE 流式推送”的骨架，
 * 子类（ReActAgent/ToolCallAgent）只需实现 step() 完成单步思考-行动。
 *
 * <p>两种运行入口：{@link #run(String)} 同步收敛为整段文本；{@link #runWithSse(String)}
 * 在虚拟线程里逐步推送，并处理超时/断连的取消与资源释放。
 * 持久化记忆仅在 conversationId 非空时启用，且只存本轮首尾问答，中间工具步骤不落库。
 *
 * @author lyx-anning
 * @title: BaseAgent
 * @date 2026/10/1414:58
 */
@Slf4j
@Data
public abstract class BaseAgent {
    /**
     * Agent name
     */
    private String name;
    /**
     * Agent description
     */
    private String description;

    /**
     * System prompt
     */
    private String systemPrompt;
    /**
     * Next step prompt
     */
    private String nextStepPrompt;
    /**
     * Agent state
     */
    private volatile AgentState state = AgentState.IDLE;

    /**
     * 取消标志：SSE 超时/断连/完成后置位，循环守卫保证不再发起下一步 LLM 调用
     */
    private volatile boolean cancelled = false;
    /**
     * Max steps
     */
    private Integer maxSteps = 10;
    /**
     * Current step
     */
    private Integer currentStep = 0;
    /**
     * Chat client
     */
    private ChatClient chatClient;
    /**
     * 会话 ID：为空时不启用持久化记忆
     */
    private String conversationId;
    /**
     * 持久化记忆：运行开始加载历史、正常结束保存结果，中间步骤不落库
     */
    private ChatMemory chatMemory;
    /**
     * Messages
     */
    private List<Message> messageList = new ArrayList<>();

    /**
     * 同步运行入口：加载历史→循环 step() 直到 FINISHED 或撞上 maxSteps→落库本轮问答。
     * 状态机守卫：非 IDLE 状态拒绝重入；异常统一转错误文案返回，不向上抛（调用方是同步接口）。
     *
     * @param userPrompt 本轮用户输入，不可为空
     * @return 各步骤结果拼接的文本（含步骤编号），失败时为错误描述
     */
    public String run(String userPrompt) {
        if (state != AgentState.IDLE) {
            throw new RuntimeException("Cannot run agent from current state: " + state);
        }
        if (StringUtil.isEmpty(userPrompt)) {
            throw new RuntimeException("User prompt cannot be empty");
        }
        state = AgentState.RUNNING;
        loadHistory();
        int runStart = messageList.size();
        messageList.add(new UserMessage(userPrompt));
        try {
            List<String> results = new ArrayList<>();
            while (currentStep < maxSteps && state == AgentState.RUNNING) {
                currentStep++;
                log.info("Executing step {}/{}", currentStep, maxSteps);
                String stepResult = step();
                String result = "step:" + currentStep + "result:" + stepResult;
                results.add(result);

            }
            if (Objects.equals(currentStep, maxSteps)) {
                state = AgentState.FINISHED;
                log.info("reached max steps:{}", maxSteps);
            }
            saveConversation(userPrompt, runStart);
            return String.join("\n", results);
        } catch (Exception e) {
            state = AgentState.ERROR;
            log.error("Error running agent: {}", e.getMessage());
            return "Error running agent: " + e.getMessage();
        }finally {
            cleanUp();
        }

    }

    /**
     * SSE 流式运行入口：返回 Emitter 后立即给调用方（Controller），实际推理由虚拟线程承载，
     * LLM 长 IO 不占 ForkJoinPool。超时/出错/完成都会触发 cancelRun 置位取消标志并中断 worker，
     * 保证连接已死后不再发起下一步 LLM 调用（烧 token）。
     *
     * @param userPrompt 本轮用户输入
     * @return 180s 超时的 {@link SseEmitter}，首包为 event:meta 携带 conversationId
     */
    public SseEmitter runWithSse(String userPrompt) {
        SseEmitter sseEmitter = new SseEmitter(180_000L);
        AtomicReference<Thread> workerRef = new AtomicReference<>();

        sseEmitter.onTimeout(() -> {
            log.warn("SSE timed out, cancelling agent run");
            cancelRun(workerRef);
            sseEmitter.complete();
        });
        sseEmitter.onError(e -> {
            log.warn("SSE connection error, cancelling agent run: {}", e.getMessage());
            cancelRun(workerRef);
        });
        sseEmitter.onCompletion(() -> {
            cancelRun(workerRef);
            cleanUp();
            log.info("SSE completed, agent resources released");
        });

        // LLM 调用是长 IO，用虚拟线程承载，避免占用 ForkJoinPool.commonPool
        Thread worker = Thread.ofVirtual()
                .name("agent-" + name)
                .start(() -> executeWithSse(userPrompt, sseEmitter));
        workerRef.set(worker);
        return sseEmitter;
    }

    private void executeWithSse(String userPrompt, SseEmitter sseEmitter) {
        try {
            // 首包推送 event:meta 携带 conversationId，供前端回显/续聊（EventSource 用 addEventListener('meta')）
            sseEmitter.send(SseEmitter.event().name("meta")
                    .data(conversationId == null ? "" : conversationId));
            if (state != AgentState.IDLE) {
                sseEmitter.send("Cannot run agent from current state: " + state);
                sseEmitter.complete();
                return;
            }
            if (StrUtil.isBlank(userPrompt)) {
                sseEmitter.send("User prompt cannot be empty");
                sseEmitter.complete();
                return;
            }
            state = AgentState.RUNNING;
            loadHistory();
            int runStart = messageList.size();
            messageList.add(new UserMessage(userPrompt));

            while (currentStep < maxSteps && state == AgentState.RUNNING && !cancelled) {
                currentStep++;
                log.info("Executing step {}/{}", currentStep, maxSteps);
                String stepResult = step();
                if (cancelled) {
                    break;
                }
                sendSseData(sseEmitter, "step:" + currentStep + "result:" + stepResult);
            }
            if (cancelled) {
                log.info("Agent run cancelled at step {}", currentStep);
                return;
            }
            saveConversation(userPrompt, runStart);
            if (state == AgentState.RUNNING) {
                sendSseData(sseEmitter, "reached max steps:" + maxSteps);
                log.info("reached max steps:{}", maxSteps);
            }
            state = AgentState.FINISHED;
            sseEmitter.complete();
        } catch (Exception e) {
            state = AgentState.ERROR;
            log.error("Error running agent: {}", e.getMessage());
            try {
                sendSseData(sseEmitter, "Error running agent: " + e.getMessage());
                sseEmitter.complete();
            } catch (IOException ex) {
                sseEmitter.completeWithError(ex);
            }
        } finally {
            cleanUp();
        }
    }

    /**
     * 按 SSE 规范安全发送：把含换行的内容拆成同一事件内的多个 data: 行，
     * 客户端（EventSource / fetch-event-source）会用 \n 自动还原，避免裸换行破坏分帧导致连接中断。
     */
    private static void sendSseData(SseEmitter emitter, String payload) throws IOException {
        SseEmitter.SseEventBuilder event = SseEmitter.event();
        String[] lines = payload.split("\r\n|\r|\n", -1);
        for (String line : lines) {
            event.data(line);
        }
        emitter.send(event);
    }

    private void cancelRun(AtomicReference<Thread> workerRef) {
        cancelled = true;
        if (state == AgentState.RUNNING) {
            state = AgentState.ERROR;
        }
        Thread worker = workerRef.get();
        if (worker != null) {
            worker.interrupt();
        }
    }


    /** 单步执行：子类实现“思考-行动”一轮，返回本步结果文本；通过 {@link #setState} 驱动循环终止 */
    public abstract String step();

    /**
     * 运行开始：将持久化历史（摘要 + 最近窗口）载入消息列表
     */
    protected void loadHistory() {
        if (chatMemory != null && StrUtil.isNotBlank(conversationId)) {
            messageList.addAll(chatMemory.get(conversationId));
        }
    }

    /**
     * 正常结束：只保存本轮 user prompt 与最终助手回答，中间思考/工具消息不落库。
     * runStart 是本轮消息的起始下标，避免误取加载历史中的旧回答。
     */
    protected void saveConversation(String userPrompt, int runStart) {
        if (chatMemory == null || StrUtil.isBlank(conversationId)) {
            return;
        }
        String finalAnswer = null;
        for (int i = messageList.size() - 1; i > runStart; i--) {
            if (messageList.get(i) instanceof AssistantMessage assistantMessage
                    && StrUtil.isNotBlank(assistantMessage.getText())) {
                finalAnswer = assistantMessage.getText();
                break;
            }
        }
        if (StrUtil.isBlank(finalAnswer)) {
            return;
        }
        chatMemory.add(conversationId, List.of(
                new UserMessage(userPrompt),
                new AssistantMessage(finalAnswer)));
    }

    protected void cleanUp(){
        messageList.clear();
        currentStep = 0;
    };


}
