package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.service.ChatConversationService;
import com.seldon.fitnessagent.service.ChatConversationService.ChatMessageView;
import com.seldon.fitnessagent.service.ChatConversationService.ConversationInfo;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 对话管理接口：新建对话（后端生成 conversationId）、历史对话列表、对话消息回显、删除对话。
 *
 * <p>userId 一律从 JWT（{@link UserContext}）取，前端不传；所有接口需携带 Bearer 令牌。
 *
 * @author lyx-anning
 */
@Tag(name = "会话管理", description = "新建对话、历史列表、消息回显、删除对话；userId 从 JWT 取，需携带 Bearer 令牌")
@RestController
@RequestMapping("/conversation")
public class ChatConversationController {

    @Resource
    private ChatConversationService chatConversationService;

    /** 新建对话：返回后端生成的 conversationId，前端持有它进行后续对话与回显。 */
    @Operation(summary = "新建对话", description = "后端生成并返回 conversationId")
    @PostMapping
    public Result<Map<String, String>> create() {
        String conversationId = chatConversationService.createConversation(UserContext.userId());
        return Result.ok(Map.of("conversationId", conversationId));
    }

    /** 历史对话列表（侧边栏回显）。 */
    @Operation(summary = "历史对话列表", description = "返回当前用户的会话列表")
    @GetMapping("/list")
    public Result<List<ConversationInfo>> list() {
        return Result.ok(chatConversationService.listConversations(UserContext.userId()));
    }

    /** 回显指定对话的历史消息。 */
    @Operation(summary = "对话消息回显", description = "返回指定会话的历史消息")
    @GetMapping("/{conversationId}/messages")
    public Result<List<ChatMessageView>> messages(@Parameter(description = "会话 ID") @PathVariable String conversationId) {
        return Result.ok(chatConversationService.getMessages(UserContext.userId(), conversationId));
    }

    /** 删除对话及其消息。 */
    @Operation(summary = "删除对话", description = "删除指定会话及其所有消息")
    @DeleteMapping("/{conversationId}")
    public Result<Void> delete(@Parameter(description = "会话 ID") @PathVariable String conversationId) {
        chatConversationService.deleteConversation(UserContext.userId(), conversationId);
        return Result.ok();
    }
}
