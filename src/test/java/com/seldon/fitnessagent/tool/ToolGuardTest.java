package com.seldon.fitnessagent.tool;

import org.junit.jupiter.api.Test;

import java.nio.file.Paths;

import static org.junit.jupiter.api.Assertions.*;

/**
 * 工具层安全护栏单测：路径穿越消毒、SSRF 地址拦截、重定向逐跳辅助。
 * 全部离线可跑，不依赖网络与 Spring 上下文。
 *
 * @author lyx-anning
 * @title: ToolGuardTest
 * @date 2026/12/22 10:20
 */
class ToolGuardTest {

    // ---------- safePath：路径穿越 ----------

    @Test
    void safePathKeepsPlainFileName() {
        String result = ToolGuard.safePath("/tmp/base", "plan.pdf");
        assertEquals(Paths.get("/tmp/base/plan.pdf").toString(), result);
    }

    @Test
    void safePathStripsDirectoryAndTraversal() {
        // 目录段与 ../ 一律剥离，只保留最后一段文件名
        assertEquals(Paths.get("/tmp/base/passwd").toString(),
                ToolGuard.safePath("/tmp/base", "../../etc/passwd"));
        assertEquals(Paths.get("/tmp/base/plan.pdf").toString(),
                ToolGuard.safePath("/tmp/base", "/etc/plan.pdf"));
        assertEquals(Paths.get("/tmp/base/x.pdf").toString(),
                ToolGuard.safePath("/tmp/base", "..\\..\\x.pdf"));
    }

    @Test
    void safePathRejectsBlankName() {
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.safePath("/tmp/base", "   "));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.safePath("/tmp/base", null));
    }

    // ---------- checkUrl：SSRF ----------

    @Test
    void checkUrlAllowsPublicHttp() {
        assertDoesNotThrow(() -> ToolGuard.checkUrl("https://example.com/plan.pdf"));
    }

    @Test
    void checkUrlRejectsNonHttpScheme() {
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("file:///etc/passwd"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("gopher://10.0.0.1:1234"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("ftp://example.com"));
    }

    @Test
    void checkUrlRejectsInternalAddresses() {
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://127.0.0.1/admin"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://localhost:8123/api/x"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://169.254.169.254/latest/meta-data/"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://100.100.100.200/meta-data/"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://192.168.1.1/"));
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://0.0.0.0/"));
    }

    @Test
    void checkUrlRejectsMissingHost() {
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl("http://"));
    }

    // ---------- 重定向逐跳辅助 ----------

    @Test
    void isRedirectCoversRedirectCodesOnly() {
        assertTrue(ToolGuard.isRedirect(301));
        assertTrue(ToolGuard.isRedirect(302));
        assertTrue(ToolGuard.isRedirect(303));
        assertTrue(ToolGuard.isRedirect(307));
        assertTrue(ToolGuard.isRedirect(308));
        assertFalse(ToolGuard.isRedirect(200));
        assertFalse(ToolGuard.isRedirect(404));
    }

    @Test
    void resolveRedirectHandlesAbsoluteAndRelative() {
        assertEquals("https://cdn.example.com/new.pdf",
                ToolGuard.resolveRedirect("https://example.com/a.pdf", "https://cdn.example.com/new.pdf"));
        // 相对 Location 要基于当前 URL 解析，否则会丢协议/主机
        assertEquals("https://example.com/docs/new.pdf",
                ToolGuard.resolveRedirect("https://example.com/a/b.pdf", "/docs/new.pdf"));
        assertEquals("https://example.com/a/new.pdf",
                ToolGuard.resolveRedirect("https://example.com/a/b.pdf", "new.pdf"));
    }

    @Test
    void resolveRedirectRejectsBlankLocation() {
        assertThrows(IllegalArgumentException.class,
                () -> ToolGuard.resolveRedirect("https://example.com/a.pdf", null));
        assertThrows(IllegalArgumentException.class,
                () -> ToolGuard.resolveRedirect("https://example.com/a.pdf", "  "));
    }

    @Test
    void redirectedUrlIsStillGuarded() {
        // 重定向后的地址必须由调用方再过一次 checkUrl：这里断言内网跳转会被拦下
        String next = ToolGuard.resolveRedirect("https://example.com/a.pdf", "http://169.254.169.254/");
        assertEquals("http://169.254.169.254/", next);
        assertThrows(IllegalArgumentException.class, () -> ToolGuard.checkUrl(next));
    }
}
