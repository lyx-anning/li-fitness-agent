package com.seldon.fitnessagent.memory;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

/**
 * 聊天记忆窗口与摘要配置。
 *
 * <p>在 application.yml 中使用：
 * <pre>
 * fit:
 *   chat:
 *     memory:
 *       max-window-messages: 20
 *       max-window-tokens: 3000
 *       summary-enabled: true
 *       summary-trigger-messages: 10
 *       summary-trigger-tokens: 1200
 *       summary-max-messages: 50
 *       summary-max-output-chars: 1200
 *       summary-model: qwen-flash
 * </pre>
 */
@Component
@ConfigurationProperties(prefix = "fit.chat.memory")
public class ChatMemoryProperties {

    private int maxWindowMessages = 20;
    private int maxWindowTokens = 3000;
    private boolean summaryEnabled = true;
    private int summaryTriggerMessages = 10;
    private int summaryTriggerTokens = 1200;
    private int summaryMaxMessages = 50;
    private int summaryMaxOutputChars = 1200;
    private String summaryModel = "qwen-flash";

    public int getMaxWindowMessages() {
        return maxWindowMessages;
    }

    public void setMaxWindowMessages(int maxWindowMessages) {
        this.maxWindowMessages = maxWindowMessages;
    }

    public int getMaxWindowTokens() {
        return maxWindowTokens;
    }

    public void setMaxWindowTokens(int maxWindowTokens) {
        this.maxWindowTokens = maxWindowTokens;
    }

    public boolean isSummaryEnabled() {
        return summaryEnabled;
    }

    public void setSummaryEnabled(boolean summaryEnabled) {
        this.summaryEnabled = summaryEnabled;
    }

    public int getSummaryTriggerMessages() {
        return summaryTriggerMessages;
    }

    public void setSummaryTriggerMessages(int summaryTriggerMessages) {
        this.summaryTriggerMessages = summaryTriggerMessages;
    }

    public int getSummaryTriggerTokens() {
        return summaryTriggerTokens;
    }

    public void setSummaryTriggerTokens(int summaryTriggerTokens) {
        this.summaryTriggerTokens = summaryTriggerTokens;
    }

    public int getSummaryMaxMessages() {
        return summaryMaxMessages;
    }

    public void setSummaryMaxMessages(int summaryMaxMessages) {
        this.summaryMaxMessages = summaryMaxMessages;
    }

    public int getSummaryMaxOutputChars() {
        return summaryMaxOutputChars;
    }

    public void setSummaryMaxOutputChars(int summaryMaxOutputChars) {
        this.summaryMaxOutputChars = summaryMaxOutputChars;
    }

    public String getSummaryModel() {
        return summaryModel;
    }

    public void setSummaryModel(String summaryModel) {
        this.summaryModel = summaryModel;
    }
}
