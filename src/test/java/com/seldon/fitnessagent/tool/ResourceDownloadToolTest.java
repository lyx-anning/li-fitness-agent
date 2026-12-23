package com.seldon.fitnessagent.tool;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author lyx-anning
 * @title: ResourceDownloadToolTest
 * @date 2026/9/2015:02
 */
class ResourceDownloadToolTest {

    @Test
    void downloadResource() {

        ResourceDownloadTool resourceDownloadTool = new ResourceDownloadTool();
        String url = "https://www.example.com/sample.png";
        resourceDownloadTool.downloadResource(url, "logo.png");

    }
}