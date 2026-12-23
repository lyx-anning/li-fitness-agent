package com.seldon.fitnessagent.tool;

import org.springframework.stereotype.Component;

import com.seldon.fitnessagent.common.PromptSanitizer;
import org.jsoup.Connection;
import org.jsoup.Jsoup;
import org.jsoup.nodes.Document;
import org.jsoup.nodes.Element;
import org.jsoup.select.Elements;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.net.URI;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 网页抓取工具：按 URL 拉取页面，返回正文纯文本，供模型阅读网页内容。
 *
 * <p>SSRF 防护：关闭 Jsoup 自动跟随重定向，改为自己逐跳请求，首跳与每一个 Location
 * 都单独过 {@link ToolGuard#checkUrl(String)}——否则外站一次 302 就能把请求送进内网
 * 或云元数据地址，绕过首跳校验。跳转上限 {@value ToolGuard#MAX_REDIRECTS} 跳。
 *
 * <p>提示注入防护：网页是**攻击者可控内容**，因此不返回原始 HTML，而是剥掉脚本后只取正文，
 * 截断到 {@value #MAX_TEXT_CHARS} 字符，再包进 {@code <untrusted_data source="web:...">} 块，
 * 配合各 agent system prompt 里的安全边界条款，把页面文字钉在“资料”位置。
 * 失败一律返回可读文案而非抛异常，便于模型在 ReAct 循环里自我纠错。
 *
 * @author lyx-anning
 * @title: WebScrapingTool
 * @date 2026/9/1816:48
 */
@Component
public class WebScrapingTool {

    /** 单跳请求超时（毫秒）：连接+读取，防外站慢响应长期占用 agent 步骤线程 */
    private static final int TIMEOUT_MS = 15_000;

    /** 返回给模型的正文上限（字符）：HTML 源码动辄几十万字符，既烧 token 又放大注入面 */
    private static final int MAX_TEXT_CHARS = 4000;

    @Tool(name = "Web Scraping Tool", description = "Scrape the content of a website given its URL.")
    public String scrapeWebsite(@ToolParam(description = "The URL of the website to scrape.") String url) {
        try {
            String current = url;
            for (int hop = 0; ; hop++) {
                ToolGuard.checkUrl(current);
                Connection.Response response = Jsoup.connect(current)
                        .followRedirects(false)
                        .timeout(TIMEOUT_MS)
                        .execute();
                int status = response.statusCode();
                if (ToolGuard.isRedirect(status)) {
                    if (hop >= ToolGuard.MAX_REDIRECTS) {
                        return "Failed to scrape content from " + url
                                + ". Error: 重定向次数超过上限 " + ToolGuard.MAX_REDIRECTS;
                    }
                    current = ToolGuard.resolveRedirect(current, response.header("Location"));
                    continue;
                }
                if (status >= 400) {
                    return "Failed to scrape content from " + url + ". Error: HTTP " + status;
                }
                return PromptSanitizer.dataBlock(extractText(response.parse()), "web:" + hostOf(current), MAX_TEXT_CHARS);
            }
        } catch (IllegalArgumentException e) {
            // 护栏拒绝（非法协议/内网地址/坏 Location），把原因回给模型
            return "Failed to scrape content from " + url + ". Error: " + e.getMessage();
        } catch (Exception e) {
            return "Failed to scrape content from " + url + ". Error: " + e.getMessage();
        }
    }

    /**
     * 抽取正文文本：先删脚本/样式等非可见内容（它们的文字不该进模型视野），
     * 再按块级标签逐段取值并用 LinkedHashSet 去掉嵌套容器带来的重复行；
     * 无匹配块时退回整体 text()。只取 text() 而非 html()，标签噪声与属性型注入载荷一并消失。
     */
    private static String extractText(Document doc) {
        doc.select("script, style, noscript, svg, template, iframe, head").remove();
        Elements blocks = doc.select("h1, h2, h3, h4, p, li, pre, blockquote, td, th, figcaption");
        Set<String> lines = new LinkedHashSet<>();
        for (Element el : blocks) {
            String text = el.text().trim();
            if (!text.isEmpty()) {
                lines.add(text);
            }
        }
        if (lines.isEmpty()) {
            String fallback = doc.body() == null ? doc.text() : doc.body().text();
            return fallback.trim();
        }
        return String.join("\n", lines);
    }

    /** 取 URL 的 host 作为来源标识；解析失败时退化为 unknown，不影响正文返回 */
    private static String hostOf(String url) {
        try {
            String host = URI.create(url.trim()).getHost();
            return host == null ? "unknown" : host;
        } catch (Exception e) {
            return "unknown";
        }
    }
}
