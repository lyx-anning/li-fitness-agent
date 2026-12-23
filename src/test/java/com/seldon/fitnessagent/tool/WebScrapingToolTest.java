package com.seldon.fitnessagent.tool;

import cn.hutool.core.lang.Assert;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author lyx-anning
 * @title: WebScrapingToolTest
 * @date 2026/9/1816:52
 */
class WebScrapingToolTest {

    @Test
    void scrapeWebsite() {
        String url = "https://libin9ioak.blog.csdn.net/article/details/152941826";
        WebScrapingTool webScrapingTool = new WebScrapingTool();
        String result = webScrapingTool.scrapeWebsite(url);
        Assert.notNull(result);
    }
}
