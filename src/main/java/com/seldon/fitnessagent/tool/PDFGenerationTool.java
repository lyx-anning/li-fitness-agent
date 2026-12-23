package com.seldon.fitnessagent.tool;

import org.springframework.stereotype.Component;

import cn.hutool.core.io.FileUtil;
import com.itextpdf.kernel.font.PdfFont;
import com.itextpdf.kernel.font.PdfFontFactory;
import com.itextpdf.kernel.pdf.PdfDocument;
import com.itextpdf.kernel.pdf.PdfWriter;
import com.itextpdf.layout.Document;
import com.itextpdf.layout.element.Paragraph;
import com.seldon.fitnessagent.constant.FileConst;
import org.springframework.ai.chat.model.ToolContext;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;

import java.nio.file.Paths;

/**
 * PDF 生成工具：把模型传入的完整正文渲染为 PDF 落到 tmp/pdf 目录。
 *
 * <p>归属隔离：文件名服务端强制加 {@code {userId}_} 前缀（防互相猜测下载他人计划），
 * 返回给模型的只是去前缀后的裸名；无身份上下文时（测试/后台任务）退化为裸名。
 * 空内容拒绝生成，避免空白页。
 *
 * @author lyx-anning
 * @title: PDFGenerationTool
 * @date 2026/9/2015:19
 */
@Component
public class PDFGenerationTool {

  @Tool(name = "generatePDF", description = "Generate a PDF file. The content parameter MUST carry the full plain-text body to render")
  public String generatePDF(
          @ToolParam(description = "Name of the file to save the generated PDF") String fileName,
          @ToolParam(description = "Full plain-text body to write into the PDF. REQUIRED, non-empty. "
                  + "This tool cannot see conversation history, so never reference earlier messages "
                  + "— copy the complete text here. Separate paragraphs with newlines") String content,
          // 框架自动注入，不进工具 schema；身份参数不经模型防伪造（同 UserProfileTool 套路）
          ToolContext toolContext) {
    // 空正文几乎都是模型只传了文件名没带内容，直接报错引导重试，不创建空白文件
    if (content == null || content.trim().isEmpty()) {
      return "Error generating PDF: content is empty. Please put the COMPLETE plain-text body "
              + "into the content parameter (the tool cannot see conversation history), "
              + "then call generatePDF again.";
    }
    String fileDir = FileConst.FILE_PATH + "/pdf";
    String filePath;
    String bareName;
    try {
      // 限制输出文件只能落在 pdf 目录内，防路径穿越
      filePath = ToolGuard.safePath(fileDir, fileName);
      // 先消毒再拼归属前缀：防恶意文件名里的目录段把前缀抵消（如 "12_../../x.pdf"）
      bareName = Paths.get(filePath).getFileName().toString();
      Object uid = toolContext == null ? null : toolContext.getContext().get(UserProfileTool.CTX_USER_ID);
      if (uid != null) {
        filePath = Paths.get(fileDir, uid + "_" + bareName).toString();
      }
    } catch (IllegalArgumentException e) {
      return "Error generating PDF: " + e.getMessage();
    }
    try {
      // 创建目录
      FileUtil.mkdir(fileDir);
      // 创建 PdfWriter 和 PdfDocument 对象
      try (PdfWriter writer = new PdfWriter(filePath);
           PdfDocument pdf = new PdfDocument(writer);
           Document document = new Document(pdf)) {
        // 自定义字体（需要人工下载字体文件到特定目录）
//                String fontPath = Paths.get("src/main/resources/static/fonts/simsun.ttf")
//                        .toAbsolutePath().toString();
//                PdfFont font = PdfFontFactory.createFont(fontPath,
//                        PdfFontFactory.EmbeddingStrategy.PREFER_EMBEDDED);
        // 使用内置中文字体
        PdfFont font = PdfFontFactory.createFont("STSongStd-Light", "UniGB-UCS2-H");
        document.setFont(font);
        // 创建段落
        Paragraph paragraph = new Paragraph(content);
        // 添加段落并关闭文档
        document.add(paragraph);
      }
      return "PDF generated successfully. File name: " + bareName
              + " (users can download it from /ai/pdf/download with this name)";
    } catch (Exception e) {
      return "Error generating PDF: " + e.getMessage();
    }
  }
}

