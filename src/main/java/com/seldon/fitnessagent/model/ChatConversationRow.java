package com.seldon.fitnessagent.model;

import lombok.Data;

/**
 * chat_conversation 表的摘要字段。
 */
@Data
public class ChatConversationRow {

    private String summary;
    private Long summaryUntilSeq;
}
