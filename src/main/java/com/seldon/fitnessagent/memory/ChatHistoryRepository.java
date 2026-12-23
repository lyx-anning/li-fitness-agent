package com.seldon.fitnessagent.memory;

import com.seldon.fitnessagent.mapper.ChatHistoryMapper;
import com.seldon.fitnessagent.model.ChatConversationRow;
import com.seldon.fitnessagent.model.ChatMessageRow;
import com.seldon.fitnessagent.model.ConversationMeta;
import org.springframework.ai.chat.messages.AssistantMessage;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.MessageType;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.ToolResponseMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.tokenizer.JTokkitTokenCountEstimator;
import org.springframework.ai.tokenizer.TokenCountEstimator;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * chat_conversation / chat_message 的 MyBatis 仓储。
 *
 * <p>与 Spring AI 官方 JdbcChatMemoryRepository 的区别：
 * 官方实现会先按 conversation_id 删除，再插入当前窗口，窗口外的历史会丢失。
 * 这里只追加消息，摘要指针单独推进，因此可以保留完整历史并支持后续摘要。
 */
@Repository
public class ChatHistoryRepository {

    private final ChatHistoryMapper chatHistoryMapper;
    private final TokenCountEstimator tokenCountEstimator = new JTokkitTokenCountEstimator();

    public ChatHistoryRepository(ChatHistoryMapper chatHistoryMapper) {
        this.chatHistoryMapper = chatHistoryMapper;
    }

    @Transactional
    public void append(String conversationId, List<Message> messages) {
        ensureConversation(conversationId);

        List<ChatMessageRow> rows = new ArrayList<>(messages.size());
        for (Message message : messages) {
            String content = message.getText() == null ? "" : message.getText();
            ChatMessageRow row = new ChatMessageRow();
            row.setConversationId(conversationId);
            row.setRole(message.getMessageType().name());
            row.setContent(content);
            row.setTokenCount(tokenCountEstimator.estimate(content));
            rows.add(row);
        }

        if (!rows.isEmpty()) {
            chatHistoryMapper.insertMessages(rows);
        }
        chatHistoryMapper.touchConversation(conversationId);
    }

    public void ensureConversation(String conversationId) {
        chatHistoryMapper.ensureConversation(conversationId);
    }

    public ConversationState getConversation(String conversationId) {
        ChatConversationRow row = chatHistoryMapper.selectConversation(conversationId);
        if (row == null) {
            return new ConversationState(null, 0L);
        }
        return new ConversationState(
                row.getSummary(),
                row.getSummaryUntilSeq() == null ? 0L : row.getSummaryUntilSeq()
        );
    }

    /**
     * 取最近窗口：只取 summary_until_seq 之后的消息，并限制消息数/token 数。
     */
    public Window findWindow(String conversationId,
                             long afterSeq,
                             int maxMessages,
                             int maxTokens) {
        int messageLimit = Math.max(1, maxMessages);
        List<ChatMessageRow> recentDesc = chatHistoryMapper.selectRecentAfter(
                conversationId, afterSeq, messageLimit);

        List<StoredMessage> selected = new ArrayList<>();
        int tokenBudget = Math.max(1, maxTokens);
        int tokens = 0;

        for (ChatMessageRow row : recentDesc) {
            StoredMessage message = toStoredMessage(row);
            if (!selected.isEmpty() && tokens + message.tokenCount() > tokenBudget) {
                break;
            }
            selected.add(message);
            tokens += message.tokenCount();
        }

        Collections.reverse(selected);
        long windowStartSeq = selected.isEmpty() ? 0L : selected.get(0).seq();
        return new Window(List.copyOf(selected), windowStartSeq);
    }

    /**
     * 取窗口之前的未摘要消息，按 seq 正序，供摘要任务处理。
     */
    public List<StoredMessage> findCandidates(String conversationId,
                                              long afterSeq,
                                              long beforeSeq,
                                              int limit) {
        if (beforeSeq <= afterSeq) {
            return List.of();
        }
        List<ChatMessageRow> rows = chatHistoryMapper.selectCandidates(
                conversationId, afterSeq, beforeSeq, Math.max(1, limit));
        List<StoredMessage> result = new ArrayList<>(rows.size());
        for (ChatMessageRow row : rows) {
            result.add(toStoredMessage(row));
        }
        return result;
    }

    /**
     * 条件更新摘要，避免多个摘要任务并发覆盖。
     */
    public boolean updateSummary(String conversationId,
                                 String summary,
                                 long newUntilSeq,
                                 long expectedUntilSeq) {
        return chatHistoryMapper.updateSummary(
                conversationId, summary, newUntilSeq, expectedUntilSeq) > 0;
    }

    @Transactional
    public void clear(String conversationId) {
        chatHistoryMapper.deleteConversation(conversationId);
    }

    // ===== 对话回显：创建 / 列表 / 历史消息 / 归属 / 删除 =====

    /** 创建一个对话行（写入 user_id + title）；已存在则仅刷新 updated_at。 */
    public void createConversation(String conversationId, Long userId, String title) {
        chatHistoryMapper.createConversation(conversationId, userId, title);
    }

    /** 查对话行（含 user_id），不存在返回 null。 */
    public ConversationMeta findConversation(String conversationId) {
        return chatHistoryMapper.selectConversationMeta(conversationId);
    }

    /** 列出某用户的对话，按最近活跃倒序。 */
    public List<ConversationMeta> listConversations(Long userId, int limit) {
        return chatHistoryMapper.selectConversationsByUser(userId, Math.max(1, limit));
    }

    /** 首次发言时补全标题（仅当标题为空）。 */
    public void fillTitleIfAbsent(String conversationId, String title) {
        chatHistoryMapper.updateTitleIfAbsent(conversationId, title);
    }

    /** 按 seq 正序取对话历史消息，用于回显。 */
    public List<ChatMessageRow> findMessages(String conversationId, int limit) {
        return chatHistoryMapper.selectMessagesAsc(conversationId, Math.max(1, limit));
    }

    /** 删除对话及其消息（先删消息再删对话，不依赖外级联）。 */
    @Transactional
    public void deleteConversationWithMessages(String conversationId) {
        chatHistoryMapper.deleteMessages(conversationId);
        chatHistoryMapper.deleteConversation(conversationId);
    }

    private StoredMessage toStoredMessage(ChatMessageRow row) {
        int tokenCount = row.getTokenCount() == null ? 0 : row.getTokenCount();
        long seq = row.getSeq() == null ? 0L : row.getSeq();
        String content = row.getContent() == null ? "" : row.getContent();
        return new StoredMessage(
                seq,
                MessageType.valueOf(row.getRole()),
                content,
                tokenCount
        );
    }

    public record ConversationState(String summary, long summaryUntilSeq) {
    }

    public record Window(List<StoredMessage> messages, long startSeq) {
    }

    public record StoredMessage(long seq, MessageType role, String content, int tokenCount) {

        public Message toMessage() {
            return switch (role) {
                case USER -> new UserMessage(content);
                case ASSISTANT -> new AssistantMessage(content);
                case SYSTEM -> new SystemMessage(content);
                case TOOL -> new ToolResponseMessage(List.of());
            };
        }
    }
}
