package com.seldon.fitnessagent.rag;

import jakarta.annotation.Resource;
import org.springframework.ai.document.Document;
import org.springframework.ai.embedding.EmbeddingModel;
import org.springframework.ai.vectorstore.SimpleVectorStore;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.context.annotation.Configuration;

import java.util.List;

/**
 * 本地内存向量库 RAG 配置（历史遗留试验链路）：用 SimpleVectorStore 把文档向量化后存在进程内存，
 * 重启即丢，仅供本地无 pgvector 时验证链路；生产检索链路走 config 包的 PgVectorVectorStoreConfig。
 * Bean 注解已摘除（方法不会被 Spring 调用），保留作对照参考。
 *
 * @author lyx-anning
 * @title: FitnessDocumentRagConfig
 * @date 2026/9/923:08
 */

@Configuration
public class FitnessDocumentRagConfig {

@Resource
    private FitnessDocumentLoader fitnessDocumentLoader;

@Resource
    private MarkdownChunkLoader markdownChunkLoader;

@Resource
    private MyDocumentEnricher myDocumentEnricher;


    //@Bean
    public VectorStore fitnessVectorStore(EmbeddingModel dashScopeEmbeddingModel) {

        SimpleVectorStore vectorStore = SimpleVectorStore.builder(dashScopeEmbeddingModel).build();

        //加载文档
        List<Document> documents = markdownChunkLoader.loadMarkDowns();
        // 加载文档，分批添加（DashScope Embedding API 限制单次 batch size 不超过 10）
        int batchSize = 10;
        for (int i = 0; i < documents.size(); i += batchSize) {
            int end = Math.min(i + batchSize, documents.size());
            vectorStore.add(documents.subList(i, end));
        }
    myDocumentEnricher.enrichByKeyword(documents);
    vectorStore.add(documents);
        return vectorStore;
    }

}
