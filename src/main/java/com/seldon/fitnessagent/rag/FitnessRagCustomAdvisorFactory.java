package com.seldon.fitnessagent.rag;

import org.springframework.ai.chat.client.advisor.api.Advisor;
import org.springframework.ai.rag.advisor.RetrievalAugmentationAdvisor;
import org.springframework.ai.rag.retrieval.search.DocumentRetriever;
import org.springframework.ai.rag.retrieval.search.VectorStoreDocumentRetriever;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;
import org.springframework.stereotype.Component;

/**
 * 自定义 RAG 检索增强 Advisor 工厂：按健身目标过滤知识库文档。
 *
 * @author lyx-anning
 */
@Component
public class FitnessRagCustomAdvisorFactory {

    /**
     * 创建按健身目标过滤的 RAG 检索 Advisor：向量相似度 ≥ 0.5 的 top3 块拼入上下文，
     * 无命中时由 {@link FitnessContextualQueryAugmenterFactory} 的拒答策略兜底。
     *
     * @param goal 目标过滤值，需传灌库 metadata 同款英文码（CUT/BULK/RECOMP）；
     *             注意本方法不做中英文归一，传中文会恒查空（归一化见 KnowledgeSearchTool，
     *             接入前需先补齐，属已知待办）
     */
    public Advisor createFitnessRagCustomAdvisor(VectorStore vectorStore, String goal) {
        // 按健身目标设置过滤表达式
        Filter.Expression expression = new FilterExpressionBuilder()
                .eq("goal", goal)
                .build();

        DocumentRetriever documentRetriever = VectorStoreDocumentRetriever.builder()
                .vectorStore(vectorStore)
                .filterExpression(expression)
                .similarityThreshold(0.5)
                .topK(3)
                .build();
        return RetrievalAugmentationAdvisor.builder()
                .documentRetriever(documentRetriever)
                .queryAugmenter(FitnessContextualQueryAugmenterFactory.createInstance())
                .build();
    }
}
