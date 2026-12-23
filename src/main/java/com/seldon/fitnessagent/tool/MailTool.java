package com.seldon.fitnessagent.tool;

/**
 * @author lyx-anning
 * @title: MailTool
 * @date 2026/9/2114:58
 */
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.mail.javamail.JavaMailSender;
import org.springframework.mail.javamail.MimeMessageHelper;
import jakarta.mail.MessagingException;
import jakarta.mail.internet.MimeMessage;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

@Component
@RequiredArgsConstructor
public class MailTool {

    private final JavaMailSender mailSender;

    @Value("${spring.mail.username}")
    private String from;

    /**
     * Spring AI 工具：发送邮件
     * @param to 收件人邮箱地址
     * @param subject 邮件标题
     * @param content 邮件正文内容，支持普通文本
     * @return 发送结果信息
     */
    @Tool(description = "当用户要求发送邮件、将内容通过邮件发给别人时调用。参数：收件人邮箱、邮件标题、邮件正文。",returnDirect = true)
    public String sendEmail(
            @ToolParam(description = "收件人邮箱地址，例如 test@qq.com") String to,
            @ToolParam(description = "邮件标题") String subject,
            @ToolParam(description = "邮件正文内容") String content
    ) {
        try {
            MimeMessage mimeMessage = mailSender.createMimeMessage();
            MimeMessageHelper helper = new MimeMessageHelper(mimeMessage, false, "UTF-8");
            helper.setFrom(from); // 和配置里username保持一致
            helper.setTo(to);
            helper.setSubject(subject);
            helper.setText(content);
            mailSender.send(mimeMessage);
            return "邮件发送成功！收件人：" + to + "，标题：" + subject;
        } catch (MessagingException e) {
            e.printStackTrace();
            return "邮件发送失败，错误信息：" + e.getMessage();
        }
    }
}
