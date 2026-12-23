package com.seldon.fitnessagent.model;

import lombok.Data;

import java.time.LocalDateTime;

/**
 * chat_conversation 的会话回显视图：面向"历史对话列表 / 打开某对话"的元数据。
 *
 * <p>与 {@link ChatConversationRow}（只映射摘要字段，服务记忆层）区分：
 * 本类服务于对话管理，摘要列不在此暴露。
 *
 * @author lyx-anning
 */
@Data
public class ConversationMeta {

    private String id;
    private Long userId;
    private String title;
    private LocalDateTime createdAt;
    private LocalDateTime updatedAt;
}
