package com.seldon.fitnessagent.tool;

import cn.hutool.core.lang.Assert;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author lyx-anning
 * @title: WebSearchToolTest
 * @date 2026/9/1816:43
 */
@SpringBootTest
class WebSearchToolTest {

  @Value("${search-api.api-key}")
  private String apiKey;
    @Test
    void searchWeb() {
      String s = new WebSearchTool(apiKey).searchWeb("最新 Ai现状");
      Assert.notNull(s);
    }
}