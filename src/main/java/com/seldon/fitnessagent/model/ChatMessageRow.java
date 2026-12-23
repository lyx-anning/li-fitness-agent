package com.seldon.fitnessagent.model;

import lombok.Data;

/**
 * chat_message 表的 MyBatis POJO。
 */
@Data
public class ChatMessageRow {

    private Long seq;
    private String conversationId;
    private String role;
    private String content;
    private Integer tokenCount;
}
