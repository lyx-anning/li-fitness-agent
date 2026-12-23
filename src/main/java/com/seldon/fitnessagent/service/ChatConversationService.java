package com.seldon.fitnessagent.service;

import cn.hutool.core.util.StrUtil;
import com.seldon.fitnessagent.common.exception.BizException;
import com.seldon.fitnessagent.common.exception.ErrorCode;
import com.seldon.fitnessagent.memory.ChatHistoryRepository;
import com.seldon.fitnessagent.model.ConversationMeta;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;
import java.util.UUID;

/**
 * 对话服务：后端生成 conversationId，负责新建、列表回显、历史消息回显、删除，并按令牌用户校验归属。
 *
 * <p>userId 一律由上层从 JWT（UserContext）传入，本服务不接受前端传 userId，防越权访问他人对话。
 *
 * @author lyx-anning
 */
@Slf4j
@Service
public class ChatConversationService {

    /** 对话列表默认返回条数。 */
    private static final int DEFAULT_LIST_LIMIT = 50;
    /** 单对话回显消息上限。 */
    private static final int MESSAGE_LIMIT = 200;
    /** 标题最大长度。 */
    private static final int TITLE_MAX_LEN = 30;

    private final ChatHistoryRepository chatHistoryRepository;

    public ChatConversationService(ChatHistoryRepository chatHistoryRepository) {
        this.chatHistoryRepository = chatHistoryRepository;
    }

    /** 新建对话：后端生成 UUID 作为 conversationId，落一行（title 暂空，首条消息时补全）。 */
    public String createConversation(Long userId) {
        String conversationId = UUID.randomUUID().toString();
        chatHistoryRepository.createConversation(conversationId, userId, null);
        log.info("新建对话: userId={}, conversationId={}", userId, conversationId);
        return conversationId;
    }

    /**
     * 聊天入口调用：确保对话存在且归属当前用户，并触发 updated_at/标题维护。
     *
     * <ul>
     *   <li>conversationId 为空 → 后端新建一个；</li>
     *   <li>对话不存在 → 以 (conversationId, userId, title) 创建；</li>
     *   <li>对话已存在且属于他人 → 抛 FORBIDDEN；</li>
     *   <li>对话已存在且属于本人 → 刷新 updated_at，标题为空则用首条消息补全。</li>
     * </ul>
     *
     * @return 最终生效的 conversationId（可直接作为 conversation_id）
     */
    public String ensureOwnedConversation(String conversationId, Long userId, String firstUserMessage) {
        if (StrUtil.isBlank(conversationId)) {
            return createConversation(userId);
        }
        ConversationMeta existing = chatHistoryRepository.findConversation(conversationId);
        if (existing == null) {
            chatHistoryRepository.createConversation(conversationId, userId, deriveTitle(firstUserMessage));
            return conversationId;
        }
        if (!userId.equals(existing.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该对话");
        }
        // 本人续聊：刷新活跃时间并补标题
        chatHistoryRepository.createConversation(conversationId, userId, null);
        chatHistoryRepository.fillTitleIfAbsent(conversationId, deriveTitle(firstUserMessage));
        return conversationId;
    }

    /** 列出当前用户的对话（回显侧边栏）。 */
    public List<ConversationInfo> listConversations(Long userId) {
        return chatHistoryRepository.listConversations(userId, DEFAULT_LIST_LIMIT).stream()
                .map(r -> new ConversationInfo(r.getId(), r.getTitle(), r.getCreatedAt(), r.getUpdatedAt()))
                .toList();
    }

    /** 回显某对话的历史消息（含归属校验）。 */
    public List<ChatMessageView> getMessages(Long userId, String conversationId) {
        if (StrUtil.isBlank(conversationId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "conversationId 不能为空");
        }
        assertOwned(userId, conversationId);
        return chatHistoryRepository.findMessages(conversationId, MESSAGE_LIMIT).stream()
                .map(m -> new ChatMessageView(m.getSeq(), m.getRole(), m.getContent()))
                .toList();
    }

    /** 删除对话及其消息（含归属校验）。 */
    public void deleteConversation(Long userId, String conversationId) {
        if (StrUtil.isBlank(conversationId)) {
            throw new BizException(ErrorCode.BAD_REQUEST, "conversationId 不能为空");
        }
        assertOwned(userId, conversationId);
        chatHistoryRepository.deleteConversationWithMessages(conversationId);
        log.info("删除对话: userId={}, conversationId={}", userId, conversationId);
    }

    private void assertOwned(Long userId, String conversationId) {
        ConversationMeta row = chatHistoryRepository.findConversation(conversationId);
        if (row == null) {
            throw new BizException(ErrorCode.NOT_FOUND, "对话不存在: " + conversationId);
        }
        if (!userId.equals(row.getUserId())) {
            throw new BizException(ErrorCode.FORBIDDEN, "无权访问该对话");
        }
    }

    /** 由首条用户消息生成短标题：去换行、截断。 */
    private String deriveTitle(String message) {
        if (StrUtil.isBlank(message)) {
            return "新对话";
        }
        String t = message.replaceAll("\\s+", " ").trim();
        return t.length() <= TITLE_MAX_LEN ? t : t.substring(0, TITLE_MAX_LEN) + "…";
    }

    /** 对话列表项。 */
    public record ConversationInfo(String conversationId, String title,
                                   LocalDateTime createdAt, LocalDateTime updatedAt) {
    }

    /** 回显的单条消息视图。 */
    public record ChatMessageView(Long seq, String role, String content) {
    }
}
