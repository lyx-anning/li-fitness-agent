package com.seldon.fitnessagent.mock;

import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.ChatOptions;
import org.springframework.ai.chat.prompt.Prompt;
import reactor.core.publisher.Flux;

import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 离线假模型：不调用任何大模型，按预设脚本返回固定内容，用于零 token 联调前端渲染 / SSE / 智能体链路。
 * <p>仅在 profile=mock（llm.mock.enabled=true）且已排除 DashScopeChatAutoConfiguration 时装配。
 * <p>脚本由 llm.mock.script 选择；当识别到请求来自 FitManus（system 含“你是 FitManus”）时，
 * 自动把回答文字与 doTerminate 工具调用放在同一帧，用于验证智能体“终止透出答案”的整条链路。
 *
 * @author lyx-anning
 */
public class MockChatModel implements ChatModel {

    /** 可选脚本类型。 */
    public enum Script {
        /** 规范 Markdown 普通回答。 */
        ANSWER,
        /** 故意畸形的 Markdown（标题/列表缺空格、分隔线挤行），测前端归一化。 */
        MARKDOWN_BROKEN,
        /** 含 ```plan / ```chart 围栏的结构化输出，测卡片与图表渲染。 */
        PLAN_CHART,
        /** 动态生成合法 GeneratedPlan JSON（解析 prompt 候选集），离线验 /api/plan/generate 全链路。 */
        PLAN_JSON;

        public static Script from(String raw) {
            if (raw == null) {
                return ANSWER;
            }
            return switch (raw.trim().toLowerCase()) {
                case "markdown-broken", "broken", "markdown" -> MARKDOWN_BROKEN;
                case "plan-chart", "plan", "chart", "structured" -> PLAN_CHART;
                case "plan-json", "planjson", "generated-plan", "training-plan" -> PLAN_JSON;
                default -> ANSWER;
            };
        }
    }

    private static final String ANSWER_TEXT = """
            ## 关于「打药」减脂

            **不建议**通过药物方式减脂，风险包括：

            - 肝损伤
            - 心血管问题
            - 内分泌紊乱

            推荐采用科学训练 + 合理饮食的路线：

            1. 每周 3–5 次中等强度有氧
            2. 热量缺口控制在 300–500 大卡
            3. 保证蛋白质摄入

            ---

            如需我为你制定一份具体的周训练计划，告诉我你的目标即可。
            """;

    private static final String BROKEN_TEXT = """
            ##风险：
            -肝损伤- 心血管问题
            - 内分泌紊乱
            -生殖系统抑制- 情绪变化

            因此，**非医疗用途不推荐使用**。

            ---#### 下一步：了解更多信息以定制方案
            1.热量缺口：你是否已明确每日热量需求？
            2.有氧安排：更倾向于哪种有氧运动？
            """;

    private static final String PLAN_CHART_TEXT = """
            基于你的档案，我给你一份 4 周的减脂安排，并附上每日宏量营养占比。

            ```plan
            {"title":"四周减脂计划","goal":"减脂","durationWeeks":4,"days":[{"day":"周一","focus":"全身循环","actions":[{"name":"开合跳","sets":3,"reps":"40秒","restSec":30},{"name":"深蹲","sets":3,"reps":"15次","restSec":45}],"estCalories":320},{"day":"周三","focus":"有氧","actions":[{"name":"快走","sets":1,"reps":"40分钟","restSec":0}],"estCalories":300}]}
            ```

            ```chart
            {"type":"pie","title":"每日宏量营养占比","metrics":[{"name":"蛋白质","value":150,"unit":"g"},{"name":"碳水","value":180,"unit":"g"},{"name":"脂肪","value":55,"unit":"g"}]}
            ```

            执行时注意循序渐进，有不适及时停止。
            """;

    private final Script script;
    private final long streamChunkDelayMs;

    public MockChatModel(Script script, long streamChunkDelayMs) {
        this.script = script;
        this.streamChunkDelayMs = streamChunkDelayMs;
    }

    private String content() {
        return switch (script) {
            case MARKDOWN_BROKEN -> BROKEN_TEXT;
            case PLAN_CHART -> PLAN_CHART_TEXT;
            case PLAN_JSON -> ANSWER_TEXT; // 兼容无 prompt 场景
            case ANSWER -> ANSWER_TEXT;
        };
    }

    @Override
    public ChatResponse call(Prompt prompt) {
        String text = resolveText(prompt);
        AssistantMessage message;
        if (isAgent(prompt)) {
            // 智能体：文字 + doTerminate 同帧，验证终止时透出最终回答
            message = new AssistantMessage(text, Map.of(), List.of(
                    new AssistantMessage.ToolCall("call_mock_terminate", "function", "doTerminate", "{}")));
        } else {
            message = new AssistantMessage(text);
        }
        return new ChatResponse(List.of(new Generation(message)));
    }

    @Override
    public Flux<ChatResponse> stream(Prompt prompt) {
        // 按行切块模拟逐 token 流；保留换行，前端拼接后与全文一致
        String[] chunks = resolveText(prompt).split("(?<=\n)");
        return Flux.fromArray(chunks)
                .delayElements(Duration.ofMillis(Math.max(1, streamChunkDelayMs)))
                .map(chunk -> new ChatResponse(List.of(new Generation(new AssistantMessage(chunk)))));
    }

    @Override
    public ChatOptions getDefaultOptions() {
        // 占位，避免 ChatClient 读取默认选项时抛 UnsupportedOperation
        return ChatOptions.builder().build();
    }

    /** 通过 system 提示词识别请求是否来自 FitManus 智能体。 */
    private static boolean isAgent(Prompt prompt) {
        if (prompt == null) {
            return false;
        }
        List<Message> instructions = prompt.getInstructions();
        return instructions.stream()
                .anyMatch(m -> m.getText() != null && m.getText().contains("你是 FitManus"));
    }

    // ------------------------------------------------------------- plan-json

    /** 候选动作行：id|名称|类别|主肌群|器材|难度|禁忌 */
    private static final Pattern CANDIDATE_LINE =
            Pattern.compile("^(\\d+)\\|([^|]*)\\|([^|]*)\\|([^|]*)\\|.*$");
    private static final Pattern DAYS_PER_WEEK = Pattern.compile("每周训练\\s*(\\d+)\\s*天");

    private String resolveText(Prompt prompt) {
        if (script == Script.PLAN_JSON) {
            return buildPlanJson(prompt);
        }
        return content();
    }

    /**
     * 从 prompt 解析候选动作清单与训练天数，动态拼出能通过 TrainingPlanService
     * 硬校验的 GeneratedPlan JSON：id 全部来自候选集、完整 7 天、训练日数相符、
     * 每日 4 个动作且同主肌群≤2、力量给 sets/reps、有氧给 durationMin。
     */
    private String buildPlanJson(Prompt prompt) {
        String joined = prompt == null ? "" : prompt.getInstructions().stream()
                .map(Message::getText)
                .filter(Objects::nonNull)
                .collect(Collectors.joining("\n"));

        int daysPerWeek = 3;
        Matcher dpw = DAYS_PER_WEEK.matcher(joined);
        if (dpw.find()) {
            daysPerWeek = Math.max(2, Math.min(6, Integer.parseInt(dpw.group(1))));
        }

        List<Cand> cands = new ArrayList<>();
        for (String line : joined.split("\n")) {
            Matcher m = CANDIDATE_LINE.matcher(line.trim());
            if (m.matches()) {
                cands.add(new Cand(Long.parseLong(m.group(1)), m.group(3), m.group(4)));
            }
        }
        if (cands.isEmpty()) {
            // 故意输出空 days，让校验器报“days 为空”，错误信息里能看到候选集未注入
            return "{\"title\":\"Mock 训练计划\",\"summary\":\"prompt 里没找到候选动作（请先执行 seed-exercise.sql）\",\"days\":[]}";
        }

        StringBuilder sb = new StringBuilder();
        sb.append("{\"title\":\"Mock 验证用训练计划\",\"summary\":\"plan-json 脚本动态生成，用于离线验证落库链路\",\"days\":[");
        int cursor = 0;
        for (int day = 1; day <= 7; day++) {
            if (day > 1) {
                sb.append(',');
            }
            sb.append("{\"dayIndex\":").append(day);
            if (day > daysPerWeek) {
                sb.append(",\"rest\":true,\"focus\":\"休息\",\"items\":[]}");
                continue;
            }
            sb.append(",\"rest\":false,\"focus\":\"训练日").append(day).append("\",\"items\":[");
            Map<String, Integer> muscleCount = new HashMap<>();
            int picked = 0;
            int guard = 0;
            while (picked < 4 && guard < cands.size() * 2) {
                Cand c = cands.get(cursor % cands.size());
                cursor++;
                guard++;
                if (muscleCount.getOrDefault(c.muscle(), 0) >= 2) {
                    continue;
                }
                muscleCount.put(c.muscle(), muscleCount.getOrDefault(c.muscle(), 0) + 1);
                if (picked > 0) {
                    sb.append(',');
                }
                sb.append("{\"exerciseId\":").append(c.id());
                if ("STRENGTH".equals(c.category())) {
                    sb.append(",\"sets\":3,\"reps\":\"8-12\"");
                } else if ("CARDIO".equals(c.category())) {
                    sb.append(",\"durationMin\":20");
                }
                sb.append('}');
                picked++;
            }
            sb.append("]}");
        }
        sb.append("]}");
        return sb.toString();
    }

    /** 候选动作解析结果：id / 类别 / 主肌群标签 */
    private record Cand(long id, String category, String muscle) {
    }
}
