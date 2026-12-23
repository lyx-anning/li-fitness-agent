package com.seldon.fitnessagent.tool;

import com.seldon.fitnessagent.constant.FileConst;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ToolContext;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

/**
 * PDF 生成工具单测：正常生成、空正文拒绝、归属前缀隔离。
 *
 * @author lyx-anning
 * @title: PDFGenerationToolTest
 * @date 2026/9/2015:21
 */
class PDFGenerationToolTest {

    private final PDFGenerationTool pdfGenerationTool = new PDFGenerationTool();

    private static Path pdfPath(String fileName) {
        return Path.of(FileConst.FILE_PATH + "/pdf", fileName);
    }

    @Test
    void generatePDF() throws Exception {
        // 无身份上下文（toolContext=null）时退化为裸名，与旧行为一致
        String result = pdfGenerationTool.generatePDF("test.pdf", "今天也是美好的一天", null);
        assertTrue(result.startsWith("PDF generated successfully"), result);
        Path file = pdfPath("test.pdf");
        assertTrue(Files.exists(file));
        // 带正文的 PDF 应有实际内容流；空白页约 937 字节，1KB 为最低门槛
        assertTrue(Files.size(file) > 1024, "生成文件过小，疑似内容未写入: " + Files.size(file));
    }

    @Test
    void generatePDFWithOwnerPrefix() throws Exception {
        Path bare = pdfPath("owner-test.pdf");
        Path owned = pdfPath("42_owner-test.pdf");
        Files.deleteIfExists(bare);
        Files.deleteIfExists(owned);

        String result = pdfGenerationTool.generatePDF("owner-test.pdf", "归属隔离验证正文",
                new ToolContext(Map.of(UserProfileTool.CTX_USER_ID, 42L)));

        assertTrue(result.startsWith("PDF generated successfully"), result);
        // 实体文件带 userId 前缀，返回给模型的只是裸名（下载接口自己再拼前缀）
        assertTrue(Files.exists(owned), "实体文件应落在 42_owner-test.pdf");
        assertFalse(Files.exists(bare), "不应产生无前缀的共享文件");
        assertTrue(result.contains("owner-test.pdf"), result);
    }

    @Test
    void blankContentReturnsErrorAndCreatesNoFile() throws Exception {
        Path file = pdfPath("should-not-exist.pdf");
        Files.deleteIfExists(file); // 避免历史残留干扰断言

        String result = pdfGenerationTool.generatePDF("should-not-exist.pdf", "   ", null);

        assertTrue(result.startsWith("Error generating PDF"), result);
        assertTrue(result.contains("content is empty"), result);
        assertFalse(Files.exists(file), "空内容不应创建文件");
    }
}
