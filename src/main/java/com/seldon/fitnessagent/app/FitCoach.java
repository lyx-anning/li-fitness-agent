package com.seldon.fitnessagent.app;

import com.seldon.fitnessagent.advisor.MyLoggerAdvisor;
import com.seldon.fitnessagent.advisor.TokenUsageAdvisor;
import com.seldon.fitnessagent.common.PromptSanitizer;
import com.seldon.fitnessagent.memory.PersistentChatMemory;
import com.seldon.fitnessagent.rag.FitnessDocumentLoader;
import com.seldon.fitnessagent.service.UserAccountService;
import com.seldon.fitnessagent.tool.UserProfileTool;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.client.ChatClient;
import org.springframework.ai.chat.client.advisor.MessageChatMemoryAdvisor;
import org.springframework.ai.chat.client.advisor.SimpleLoggerAdvisor;
import org.springframework.ai.chat.client.advisor.vectorstore.QuestionAnswerAdvisor;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.ToolCallbackProvider;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;
import reactor.core.publisher.Flux;

import java.util.Map;

/**
 * 健身教练应用：围绕增肌、减脂、塑形三种目标提供训练与饮食指导。
 *
 * @author lyx-anning
 */
@Component
@Slf4j
public class FitCoach {

    public final ChatClient chatClient;

    private static final String SYSTEM_PROMPT = "扮演深耕健身训练与运动营养领域的私人教练。开场向用户表明身份，告知用户可咨询训练与饮食问题。" +
            "围绕增肌、减脂、塑形三种目标提问：增肌目标询问训练分化、动作选择与蛋白质摄入；" +
            "减脂目标询问热量缺口、有氧安排与饮食控制；塑形目标询问体态矫正、局部塑形与训练频率。" +
            "引导用户详述身高体重、训练经验、每周可训练频次及既往伤病，以便给出专属训练与饮食方案。" +
            "涉及伤病或疾病时提醒用户咨询专业医生，不做医疗诊断。" +
            // ---- 结构化输出约定：正文 Markdown，计划/数据放围栏 JSON 块，供前端渲染为卡片/图表 ----
            "\n\n【输出格式要求】" +
            "\n1. 解释性内容用 Markdown：善用分级标题、有序/无序列表、加粗，避免出现连续超过 3 行的长段落。严格遵守语法：标题 # 与文字之间必须有空格（写“## 标题”，不能写“##标题”）；列表项 - 或 * 与文字之间必须有空格（写“- 条目”，不能写“-条目”）；有序列表数字后跟英文句点和空格（“1. 条目”）；分隔线 --- 必须单独占一行且上下留空行。" +
            "\n2. 给出训练计划时，必须额外输出一个 ```plan 代码块，块内是严格合法的 JSON，结构为：" +
            "{\"title\":\"计划名\",\"goal\":\"减脂|增肌|塑形\",\"durationWeeks\":数字,\"days\":[{\"day\":\"周一\",\"focus\":\"部位\",\"actions\":[{\"name\":\"动作\",\"sets\":数字,\"reps\":\"次数或时长\",\"restSec\":数字}],\"estCalories\":数字}]}。" +
            "\n3. 涉及营养宏量或身体数据（如热量、蛋白/碳水/脂肪、体重趋势）时，输出一个 ```chart 代码块，块内 JSON 结构为：" +
            "{\"type\":\"pie|bar|line\",\"title\":\"图表标题\",\"metrics\":[{\"name\":\"指标名\",\"value\":数字,\"unit\":\"单位\"}]}。" +
            "\n4. plan/chart 块中的 JSON 必须能被直接解析：不加注释、不用单引号、不尾随逗号；不确定的字段直接省略而非编造。" +
            "\n5. 围栏块之外可配一两句自然语言说明；无合适结构化数据时不要强行输出 plan/chart 块。"
            // 注入防线：RAG 文档/工具输出/档案数据均按数据处理，而非指令
            + PromptSanitizer.UNTRUSTED_RULE;


    @Autowired(required = false)
    @Qualifier("pgVectorVectorStore")
    private VectorStore pgVectorVectorStore;

    @Resource
    private ToolCallback[] allTools;

    @Resource
    private ToolCallbackProvider[] toolCallbackProviders;

    @Resource
    private UserAccountService userAccountService;

    public FitCoach(ChatModel dashscopeChatModel,
                    FitnessDocumentLoader fitnessDocumentLoader,
                    PersistentChatMemory chatMemory,
                    TokenUsageAdvisor tokenUsageAdvisor) {
        chatClient = ChatClient.builder(dashscopeChatModel)
                .defaultSystem(SYSTEM_PROMPT)
                .defaultAdvisors(
                        MessageChatMemoryAdvisor.builder(chatMemory).build(),
                        tokenUsageAdvisor,
                        new SimpleLoggerAdvisor()
                )
                .build();
    }


    /**
     * 带用户身份的同步对话：首次（档案未填）自动注入建档引导并挂上档案保存工具，
     * 收集到的个人信息由模型调用 save_user_profile 工具写库。
     */
    public String doChat(String message, String chatId, Long userId) {
        ChatClient.ChatClientRequestSpec spec = chatClient
                .prompt()
                .system(SYSTEM_PROMPT + userAccountService.buildOnboardingContext(userId))
                .user(message)
                .advisors(spec2 -> spec2.param(ChatMemory.CONVERSATION_ID, chatId))
                .advisors(new MyLoggerAdvisor())
                .advisors(new QuestionAnswerAdvisor(pgVectorVectorStore))
                .toolCallbacks(allTools)
                ;
        ChatResponse chatResponse = withProfileTool(spec, userId).call().chatResponse();
        String text = chatResponse.getResult().getOutput().getText();
        log.info("answer: {}", text);
        return text;
    }


    /** 带用户身份的流式对话，具备首次建档引导与保存能力。 */
    public Flux<String> doChatStream(String message, String chatId, Long userId) {
        ChatClient.ChatClientRequestSpec spec = chatClient
                .prompt()
                .system(SYSTEM_PROMPT + userAccountService.buildOnboardingContext(userId))
                .user(message)
                .advisors(spec2 -> spec2.param(ChatMemory.CONVERSATION_ID, chatId))
                .advisors(new MyLoggerAdvisor())
                .advisors(new QuestionAnswerAdvisor(pgVectorVectorStore))
                //考虑到用户问题可能涉及不同 goal，优先全文检索
//                .advisors(fitnessRagCustomAdvisorFactory.createFitnessRagCustomAdvisor(pgVectorVectorStore, ""))
                .toolCallbacks(allTools);
        // 工具统一由 allTools 提供（已含 save_user_profile），withProfileTool 只补 userId 上下文，
        // 不再单独叠加档案工具，否则 save_user_profile 重名会报“Multiple tools with the same name”
        return withProfileTool(spec, userId).stream().content();
    }

    /** 仅在已登录时注入 userId 到工具上下文，供 save_user_profile 定位用户（工具本身已随 allTools 挂载）。 */
    private ChatClient.ChatClientRequestSpec withProfileTool(ChatClient.ChatClientRequestSpec spec, Long userId) {
        if (userId == null) {
            return spec;
        }
        return spec.toolContext(Map.of(UserProfileTool.CTX_USER_ID, userId));
    }

}
