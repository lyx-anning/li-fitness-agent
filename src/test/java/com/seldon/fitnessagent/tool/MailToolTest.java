package com.seldon.fitnessagent.tool;

import jakarta.annotation.Resource;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;

import static org.junit.jupiter.api.Assertions.*;

/**
 * @author lyx-anning
 * @title: MailToolTest
 * @date 2026/9/2115:04
 */
@SpringBootTest
class MailToolTest {

  @Resource
  private MailTool mailTool;

    @Test
    void sendEmail() {

      String address = "myblue507@icloud.com";
      String subject = "Test Email";
      String content = "This is a test email sent from a Java application.";
      mailTool.sendEmail(address, subject, content);
    }
}