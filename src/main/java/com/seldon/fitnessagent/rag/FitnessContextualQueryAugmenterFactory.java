package com.seldon.fitnessagent.rag;

import org.springframework.ai.chat.prompt.PromptTemplate;
import org.springframework.ai.rag.generation.augmentation.ContextualQueryAugmenter;

/**
 * 上下文查询增强器工厂：知识库无命中时拒答，防止幻觉。
 *
 * @author lyx-anning
 */
public class FitnessContextualQueryAugmenterFactory {

    /**
     * 构建增强器：检索结果为空时不允许模型自由发挥（allowEmptyContext=false），
     * 而是用固定话术拒答，把回答锁在知识库证据范围内。
     *
     * @return 接入 RetrievalAugmentationAdvisor 使用的 augmenter
     */
    public static ContextualQueryAugmenter createInstance() {
        PromptTemplate emptyContextPromptTemplate = new PromptTemplate("""
                你应该输出下面的内容：
                抱歉，我只能回答健身训练与运动营养相关的问题，其他内容暂时帮不到您哦。
                """);
        return ContextualQueryAugmenter.builder()
                .allowEmptyContext(false)
                .emptyContextPromptTemplate(emptyContextPromptTemplate)
                .build();
    }
}
