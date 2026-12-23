package com.seldon.fitnessagent.rag;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

/**
 * @author lyx-anning
 * @title: FitnessRagIndexServiceTest
 * @date 2026/12/1522:12
 */
@SpringBootTest
@ActiveProfiles("local")
class FitnessRagIndexServiceTest {
  @Autowired
  private FitnessRagIndexService fitnessRagIndexService;

    @Test
    void index() {
      fitnessRagIndexService.index(false);
    }
}