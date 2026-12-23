package com.seldon.fitnessagent.tool;

import org.springframework.stereotype.Component;

import cn.hutool.http.HttpRequest;
import cn.hutool.http.HttpResponse;
import com.seldon.fitnessagent.constant.FileConst;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.io.File;

/**
 * 资源下载工具：把外网资源下载到 tmp/download 目录，供后续解析或生成交付物。
 *
 * <p>护栏：文件名经 {@link ToolGuard#safePath(String, String)} 限制在下载目录内（防路径穿越）；
 * URL 逐跳过 {@link ToolGuard#checkUrl(String)}（防 SSRF），并关闭 HTTP 客户端自动跟随重定向、
 * 手动限制最多 {@value ToolGuard#MAX_REDIRECTS} 跳——否则外站一次 302 即可把下载指向内网地址。
 * 仅在最终响应为 2xx 时落盘，避免把错误页存成资源。
 *
 * @author lyx-anning
 * @title: ResourceDownloadTool
 * @date 2026/9/2013:43
 */
@Component
public class ResourceDownloadTool {

    /** 单跳请求超时（毫秒）：连接+读取 */
    private static final int TIMEOUT_MS = 30_000;

    @Tool(name = "Resource Download Tool", description = "Download a resource from the given URL and save it to the local file system.")
    public String downloadResource(@ToolParam(description = "The URL of the resource") String url, @ToolParam(description = "The name of the file to save the resource") String fileName) {

        String downloadPath;
        try {
            // 文件名消毒与目录约束：先于任何网络请求，避免白下载后才发现落不了盘
            downloadPath = ToolGuard.safePath(FileConst.DOWNLOAD_PATH, fileName);
        } catch (IllegalArgumentException e) {
            return "Download rejected: " + e.getMessage();
        }

        try {
            String current = url;
            for (int hop = 0; ; hop++) {
                // SSRF 护栏：首跳与每一跳重定向后的地址都要重新校验
                ToolGuard.checkUrl(current);
                try (HttpResponse response = HttpRequest.get(current)
                        .setFollowRedirects(false)
                        .timeout(TIMEOUT_MS)
                        .executeAsync()) {
                    int status = response.getStatus();
                    if (ToolGuard.isRedirect(status)) {
                        if (hop >= ToolGuard.MAX_REDIRECTS) {
                            return "Failed to download resource from " + url
                                    + ". Error: 重定向次数超过上限 " + ToolGuard.MAX_REDIRECTS;
                        }
                        current = ToolGuard.resolveRedirect(current, response.header("Location"));
                        continue;
                    }
                    if (!response.isOk()) {
                        return "Failed to download resource from " + url + ". Error: HTTP " + status;
                    }
                    response.writeBody(new File(downloadPath));
                    break;
                }
            }
        } catch (IllegalArgumentException e) {
            // 护栏拒绝（非法协议/内网地址/坏 Location），把原因回给模型
            return "Download rejected: " + e.getMessage();
        } catch (Exception e) {
            return "Failed to download resource from " + url;
        }
        return "Downloaded resource from " + url;
    }
}
