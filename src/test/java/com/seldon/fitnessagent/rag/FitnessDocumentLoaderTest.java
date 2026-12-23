package com.seldon.fitnessagent.rag;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.boot.test.context.SpringBootTest;

import java.util.List;

/**
 * @author lyx-anning
 * @title: FitnessDocumentLoaderTest
 * @date 2026/9/923:01
 */

@SpringBootTest
class FitnessDocumentLoaderTest {

  @Resource
  private MarkdownChunkLoader markdownChunkLoader;

  @Resource
  private VectorStore pgVectorVectorStore;

    @Test
    void loadMarkDowns() {
      List<Document> documents = markdownChunkLoader.loadMarkDowns();
      System.out.println(documents);
    }

    @Test
    void loadMarkDownsToPg() {
      List<Document> documents = markdownChunkLoader.loadMarkDowns();
      pgVectorVectorStore.add(documents);
      System.out.println(documents);
    }
}