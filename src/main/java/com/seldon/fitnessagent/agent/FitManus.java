package com.seldon.fitnessagent.agent;

import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import com.seldon.fitnessagent.advisor.TokenUsageAdvisor;
import com.seldon.fitnessagent.common.PromptSanitizer;

import java.util.Map;

/**
 * 健身任务智能体：基于 ReAct 模式自主规划并完成训练计划制定等复杂任务。
 *
 * @author lyx-anning
 */
public class FitManus extends ToolCallAgent {

    /** 轻量构造：无用户身份场景（如测试），不带工具上下文与 token 配额 */
    public FitManus(ToolCallback[] allTools, ChatModel dashscopeChatModel,
                    ChatMemory chatMemory, String conversationId) {
        this(allTools, dashscopeChatModel, chatMemory, conversationId, null, null, null);
    }

    /**
     * 完整构造：创建带用户身份的健身任务智能体。
     *
     * @param userId            当前用户 id，非空时注入工具上下文（save_user_profile 定位归属）
     *                          并供 TokenUsageAdvisor 做每日 token 配额
     * @param onboardingContext 建档引导上下文（拼进 system prompt），未建档时提示模型引导补全
     * @param tokenUsageAdvisor token 用量拦截 Advisor，null 则不启用配额管控
     */
    public FitManus(ToolCallback[] allTools, ChatModel dashscopeChatModel,
                    ChatMemory chatMemory, String conversationId, Long userId, String onboardingContext,
                    TokenUsageAdvisor tokenUsageAdvisor) {
        super(allTools);
        this.setName("FitManus");
        this.setDescription("FitManus 是一个能自主规划并完成健身训练计划制定任务的智能体。");
        this.setMaxSteps(10);
        this.setChatMemory(chatMemory);
        this.setConversationId(conversationId);
        String SYSTEM_PROMPT = """
                你是 FitManus，一个专注于健身领域的智能助手，能调用多种工具完成复杂任务（检索训练与营养知识、
                制定周期性训练计划、生成计划 PDF 并通过邮件发送、保存用户档案）。
                【何时用工具】仅当确实需要时才调用工具：制定周期训练计划、需要专业检索佐证、生成 PDF、发邮件、存档案。
                【何时直接回答】打招呼、闲聊、常识性建议、简单咨询（如“吃什么减脂”）等，直接用你的专业知识给出结构化回答，不要调用任何工具。
                【避免死循环】同一个工具连续返回“未检索到/失败”时，最多再试一次，仍无果就停止重试，改用自身专业知识作答。
                【Markdown 语法】回答用 Markdown 时严格遵守：标题 # 与文字必须有空格（“## 标题”而非“##标题”）；列表项 - 或 * 与文字必须有空格（“- 条目”而非“-条目”）；有序列表“1. 条目”；分隔线 --- 单独成行且上下留空行。
                【结束方式】任务完成或无法继续时，调用 doTerminate 工具结束；调用前必须先用自然语言给出完整、直接回答用户问题的最终结论（可用 Markdown），不要只罗列工具输出。特别注意：最终结论文字必须与 doTerminate 写在同一条消息里，严禁只调用 doTerminate 而不输出任何回答文字。
                """ + (onboardingContext == null ? "" : onboardingContext)
                // FitManus 能联网抓取/下载/发邮件/写盘，工具输出是主要注入面，必须声明数据与指令边界
                + PromptSanitizer.UNTRUSTED_RULE;
        this.setSystemPrompt(SYSTEM_PROMPT);
        // 将当前用户身份注入工具上下文，供 save_user_profile 工具定位 userId
        if (userId != null) {
            this.setToolContextMap(Map.of("userId", userId));
            // 同时供 TokenUsageAdvisor 在异步线程下识别用户做每日 token 配额
            this.setQuotaUserId(userId);
        }
        String NEXT_STEP_PROMPT = """
                每一步先判断：能否直接用已有专业知识回答？能就在本条消息里先写出完整回答文字，再调用 doTerminate（文字与工具调用同帧），切勿只调 doTerminate 不写字。
                需要工具时，只选最合适的一个，不要重复调用已返回空结果或失败的工具。
                工具无结果或失败时，不要反复重试，立即改用自身知识作答。
                如需结束交互，请调用 `doTerminate` 工具（注意工具名是 doTerminate，不是 terminate）。
                """;
        this.setNextStepPrompt(NEXT_STEP_PROMPT);
        ChatClient.Builder builder = ChatClient.builder(dashscopeChatModel)
                .defaultAdvisors(
                        new SimpleLoggerAdvisor()
                );
        if (tokenUsageAdvisor != null) {
            builder.defaultAdvisors(tokenUsageAdvisor);
        }
        ChatClient chatClient = builder.build();
        this.setChatClient(chatClient);
    }
}
