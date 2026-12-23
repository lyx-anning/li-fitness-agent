package com.seldon.fitnessagent.tool.config;

import com.seldon.fitnessagent.tool.FileOptionTools;
import com.seldon.fitnessagent.tool.KnowledgeSearchTool;
import com.seldon.fitnessagent.tool.MailTool;
import com.seldon.fitnessagent.tool.PDFGenerationTool;
import com.seldon.fitnessagent.tool.ResourceDownloadTool;
import com.seldon.fitnessagent.tool.TerminateTool;
import com.seldon.fitnessagent.tool.UserProfileTool;
import com.seldon.fitnessagent.tool.WebScrapingTool;
import com.seldon.fitnessagent.tool.WebSearchTool;
import org.springframework.ai.support.ToolCallbacks;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.util.ArrayList;
import java.util.List;

/**
 * 工具注册中心：把各 @Tool 工具 bean 统一收拢成 {@code allTools} 数组，供
 * FitManus/FitCoach 注入给模型调用。本方法参数即“模型能力清单”——
 * 少收一个参数 = 全局下线该工具，增减能力只看这里。
 *
 * <p>工具全部为无状态单例 bean（依赖注入配置/客户端，禁止请求级可变字段）；
 * 运行时身份（userId）走 ToolCallAgent 的 toolContextMap 旁路传递，不进工具字段。
 * WebSearchTool 为条件 bean（search-api.enabled=true 才存在），此处用 ObjectProvider
 * 可选收集：未启用时静默跳过，不影响其余工具注册。
 *
 * @author lyx-anning
 * @title: ToolRegistration
 * @date 2026/9/2015:24
 */
@Configuration
public class ToolRegistration {

    @Bean
    public ToolCallback[] allTools(FileOptionTools fileOptionTools,
                                   PDFGenerationTool pdfGenerationTool,
                                   ResourceDownloadTool resourceDownloadTool,
                                   WebScrapingTool webScrapingTool,
                                   KnowledgeSearchTool knowledgeSearchTool,
                                   MailTool mailTool,
                                   UserProfileTool userProfileTool,
                                   TerminateTool terminateTool,
                                   ObjectProvider<WebSearchTool> webSearchToolProvider) {
        List<Object> tools = new ArrayList<>(List.of(
                fileOptionTools,
                pdfGenerationTool,
                resourceDownloadTool,
                webScrapingTool,
                knowledgeSearchTool,
                mailTool,
                userProfileTool,
                terminateTool));
        // 条件 bean：search-api.enabled=true 时才存在，未启用则不进工具清单
        WebSearchTool webSearchTool = webSearchToolProvider.getIfAvailable();
        if (webSearchTool != null) {
            tools.add(webSearchTool);
        }
        return ToolCallbacks.from(tools.toArray());
    }
}
