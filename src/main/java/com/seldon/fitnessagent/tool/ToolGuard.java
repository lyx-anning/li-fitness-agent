package com.seldon.fitnessagent.tool;

import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.nio.file.Path;
import java.nio.file.Paths;

/**
 * 工具层安全护栏：路径穿越与 SSRF 校验。
 * <p>工具参数由大模型生成，可能受提示词注入操控，落盘/外联前必须经过本类消毒。</p>
 *
 * @author lyx-anning
 */
public final class ToolGuard {

    /** 外联工具手动跟随重定向的最大跳数，超限按失败处理，防跳转环与无限重定向拖死请求线程。 */
    public static final int MAX_REDIRECTS = 5;

    private ToolGuard() {
    }

    /**
     * 将文件名解析为 baseDir 下的安全绝对路径：只保留最后一段名称（剥离目录/绝对路径/../），
     * 再校验结果仍位于 baseDir 内。违规抛 IllegalArgumentException。
     */
    public static String safePath(String baseDir, String fileName) {
        if (fileName == null || fileName.isBlank()) {
            throw new IllegalArgumentException("文件名不能为空");
        }
        Path nameOnly = Paths.get(fileName.replace('\\', '/')).getFileName();
        if (nameOnly == null || nameOnly.toString().isBlank()) {
            throw new IllegalArgumentException("非法文件名: " + fileName);
        }
        Path base = Paths.get(baseDir).toAbsolutePath().normalize();
        Path target = base.resolve(nameOnly.toString()).normalize();
        if (!target.startsWith(base)) {
            throw new IllegalArgumentException("非法文件名: " + fileName);
        }
        return target.toString();
    }

    /**
     * SSRF 校验：仅允许 http/https，且域名解析后的地址不得为回环/内网/链路本地（含云元数据
     * 169.254.169.254）/CGN 网段（含阿里云 100.100.100.200）等内部地址。
     * <p>注一：校验与实际请求之间存在 DNS rebinding 的理论窗口，如需更强可改为解析后按 IP 请求。</p>
     * <p>注二：HTTP 客户端必须关闭自动跟随重定向，对每一跳的 Location 都再调一次本方法，
     * 否则外站一次 302 就能把请求送进内网（见 {@link #isRedirect(int)} 与 {@link #resolveRedirect(String, String)}）。</p>
     */
    public static void checkUrl(String url) {
        URI uri;
        try {
            uri = URI.create(url.trim());
        } catch (Exception e) {
            throw new IllegalArgumentException("非法 URL");
        }
        String scheme = uri.getScheme();
        if (scheme == null || !(scheme.equalsIgnoreCase("http") || scheme.equalsIgnoreCase("https"))) {
            throw new IllegalArgumentException("仅允许 http/https 协议");
        }
        String host = uri.getHost();
        if (host == null || host.isBlank()) {
            throw new IllegalArgumentException("URL 缺少主机名");
        }
        try {
            for (InetAddress addr : InetAddress.getAllByName(host)) {
                if (isBlocked(addr)) {
                    throw new IllegalArgumentException("禁止访问内网地址: " + host);
                }
            }
        } catch (UnknownHostException e) {
            throw new IllegalArgumentException("域名无法解析: " + host);
        }
    }

    /** 状态码是否为需要跟随的重定向（301/302/303/307/308）。 */
    public static boolean isRedirect(int status) {
        return status == 301 || status == 302 || status == 303 || status == 307 || status == 308;
    }

    /**
     * 把响应头 Location 解析为绝对 URL（兼容相对路径形式的 Location）。
     * 返回结果只是拼合，调用方必须再过一次 {@link #checkUrl(String)} 才能发起下一跳请求。
     */
    public static String resolveRedirect(String baseUrl, String location) {
        if (location == null || location.isBlank()) {
            throw new IllegalArgumentException("重定向缺少 Location");
        }
        try {
            return URI.create(baseUrl.trim()).resolve(location.trim()).toString();
        } catch (Exception e) {
            throw new IllegalArgumentException("非法重定向地址: " + location);
        }
    }

    private static boolean isBlocked(InetAddress addr) {
        if (addr.isLoopbackAddress() || addr.isSiteLocalAddress() || addr.isLinkLocalAddress()
                || addr.isAnyLocalAddress() || addr.isMulticastAddress()) {
            return true;
        }
        byte[] b = addr.getAddress();
        if (b.length == 4) {
            int o0 = b[0] & 0xFF;
            int o1 = b[1] & 0xFF;
            // 100.64.0.0/10 CGN（含阿里云元数据 100.100.100.200）
            if (o0 == 100 && o1 >= 64 && o1 <= 127) {
                return true;
            }
            // 0.0.0.0/8
            return o0 == 0;
        }
        return false;
    }
}
