package com.seldon.fitnessagent.agent;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Assertions;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.UUID;

/**
 * @author lyx-anning
 */
@SpringBootTest
class FitManusTest {

    @Resource
    private ToolCallback[] allTools;

    @Resource
    private ChatModel dashscopeChatModel;

    @Resource
    private ChatMemory chatMemory;

    @Test
    void run() {
        FitManus fitManus = new FitManus(allTools, dashscopeChatModel,
                chatMemory, "test-" + UUID.randomUUID());
        String userPrompt = """
                我是一名健身新手，目标是减脂，每周可训练 4 次。
                请检索合适的训练与营养知识，制定一份详细的一周训练计划，
                并以 PDF 格式输出。""";
        String answer = fitManus.run(userPrompt);
        Assertions.assertNotNull(answer);
    }
}
