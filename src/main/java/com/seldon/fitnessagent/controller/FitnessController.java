package com.seldon.fitnessagent.controller;

import com.seldon.fitnessagent.agent.FitManus;
import com.seldon.fitnessagent.advisor.TokenUsageAdvisor;
import com.seldon.fitnessagent.app.FitCoach;
import com.seldon.fitnessagent.common.Result;
import com.seldon.fitnessagent.common.UserContext;
import com.seldon.fitnessagent.constant.FileConst;
import com.seldon.fitnessagent.service.ChatConversationService;
import com.seldon.fitnessagent.service.UserAccountService;
import com.seldon.fitnessagent.tool.ToolGuard;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.memory.ChatMemory;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.http.ContentDisposition;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.http.codec.ServerSentEvent;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;
import reactor.core.publisher.Flux;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * 健身助手接口：同步对话、SSE 流式对话、FitManus 自主任务。
 *
 * @author lyx-anning
 */
@Tag(name = "健身助手", description = "同步对话、SSE 流式对话、FitManus 自主任务；需携带 Bearer 令牌")
@RestController
@RequestMapping("/ai/")
public class FitnessController {

    @Resource
    private FitCoach fitCoach;

    @Resource
    private ToolCallback[] allTools;

    @Resource
    private ChatModel dashscopeChatModel;

    @Resource
    private ChatMemory chatMemory;

    @Resource
    private UserAccountService userAccountService;

    @Resource
    private ChatConversationService chatConversationService;

    @Resource
    private TokenUsageAdvisor tokenUsageAdvisor;

    @Operation(summary = "同步对话", description = "一次性返回完整回复；conversationId 为空则后端新建会话")
    @GetMapping("/syncChat")
    public Result<SyncChatResult> syncChat(
            @Parameter(description = "用户消息") String message,
            @Parameter(description = "会话 ID，可为空") String conversationId) {
        String cid = resolveConversation(conversationId, message);
        String reply = fitCoach.doChat(message, cid, currentUserId());
        return Result.ok(new SyncChatResult(cid, reply));
    }

    @Operation(summary = "流式对话 (Flux/SSE)", description = "服务端事件流逐块返回；首包 event:meta 携带 conversationId")
    @GetMapping(value = "/fitness/chat/sse", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<ServerSentEvent<String>> streamChat(
            @Parameter(description = "用户消息") String message,
            @Parameter(description = "会话 ID，可为空") String conversationId) {
        String cid = resolveConversation(conversationId, message);
        // 首包 event:meta 携带 conversationId（EventSource 用 addEventListener('meta') 读取），后续为默认 data 事件
        return Flux.concat(
                Flux.just(ServerSentEvent.builder(cid).event("meta").build()),
                fitCoach.doChatStream(message, cid, currentUserId())
                        .map(chunk -> ServerSentEvent.builder(chunk).build()));
    }


    @Operation(summary = "流式对话 (SseEmitter)", description = "基于 SseEmitter 的流式对话，首事件 meta 回传 conversationId")
    @GetMapping(value = "/streamChatWithSseEmitter")
    public SseEmitter doChatWithSseEmitter(
            @Parameter(description = "用户消息") String message,
            @Parameter(description = "会话 ID，可为空") String conversationId) throws IOException {
        String cid = resolveConversation(conversationId, message);
        SseEmitter sseEmitter = new SseEmitter(300000L);
        sseEmitter.send(SseEmitter.event().name("meta").data(cid));
        fitCoach.doChatStream(message, cid, currentUserId())
                .subscribe(chunk -> {
                    try {
                        sseEmitter.send(chunk);
                    } catch (IOException e) {
                        sseEmitter.completeWithError(e);
                    }
                }, sseEmitter::completeWithError, sseEmitter::complete);
        return sseEmitter;
    }



    @Operation(summary = "FitManus 自主任务", description = "ReAct 智能体自主多步执行工具，SSE 流式返回过思考与动作")
    @GetMapping(value = "/manus/chat")
    public SseEmitter doChatWithManus(
            @Parameter(description = "任务描述") String message,
            @Parameter(description = "会话 ID，可为空") String conversationId) {
        Long userId = currentUserId();
        String cid = resolveConversation(conversationId, message);
        FitManus fitManus = new FitManus(allTools, dashscopeChatModel, chatMemory, cid,
                userId, userAccountService.buildOnboardingContext(userId), tokenUsageAdvisor);
        // BaseAgent.runWithSse 会先推送一条 event:meta 携带 conversationId
        return fitManus.runWithSse(message);
    }

    @Operation(summary = "下载生成的 PDF", description = "按文件名从 tmp/pdf 下载当前用户的文件；需登录，仅允许纯文件名，仅限 .pdf。归属隔离：服务端自动拼 {userId}_ 前缀定位实体文件，前端只传对话里的裸名")
    @GetMapping("/pdf/download")
    public ResponseEntity<byte[]> downloadPdf(
            @Parameter(description = "PDF 文件名（工具返回的裸名），如 减脂训练计划.pdf") String fileName) {
        Path path;
        try {
            if (fileName == null || !fileName.toLowerCase().endsWith(".pdf")) {
                return ResponseEntity.badRequest().build();
            }
            // 路径护栏：先剥离目录/..得消毒裸名，再拼当前用户归属前缀定位实体文件——
            // 顺序不可倒，否则 "x/../../y.pdf" 类输入会把前缀抵消造成横向越权
            String bareName = Path.of(ToolGuard.safePath(FileConst.FILE_PATH + "/pdf", fileName)).getFileName().toString();
            Long userId = currentUserId();
            path = Path.of(FileConst.FILE_PATH + "/pdf", userId + "_" + bareName);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().build();
        }
        if (!Files.exists(path) || !Files.isRegularFile(path)) {
            return ResponseEntity.notFound().build();
        }
        try {
            byte[] bytes = Files.readAllBytes(path);
            // 展示名用用户传来的裸名（不带归属前缀），中文按 RFC 5987 filename* 编码
            ContentDisposition disposition = ContentDisposition.attachment()
                    .filename(Path.of(bareDisplayName(fileName)).toString(), StandardCharsets.UTF_8)
                    .build();
            return ResponseEntity.ok()
                    .header(HttpHeaders.CONTENT_DISPOSITION, disposition.toString())
                    .contentType(MediaType.APPLICATION_PDF)
                    .contentLength(bytes.length)
                    .body(bytes);
        } catch (IOException e) {
            return ResponseEntity.internalServerError().build();
        }
    }

    /** 当前登录用户 id，需在请求线程同步读取（ThreadLocal 不跨异步线程）。 */
    private Long currentUserId() {
        return UserContext.userId();
    }

    /** 下载展示名：去掉目录段只留最后一段，防响应头注入/路径泄露 */
    private static String bareDisplayName(String fileName) {
        return Path.of(fileName.replace('\\', '/')).getFileName() == null
                ? "download.pdf" : Path.of(fileName.replace('\\', '/')).getFileName().toString();
    }

    /**
     * 解析并确保对话合法：conversationId 为空则后端新建；已存在则校验归属（非本人 FORBIDDEN），
     * 并刷新活跃时间/补全标题。返回直接用作 conversation_id 的 conversationId。需在请求线程同步调用。
     */
    private String resolveConversation(String conversationId, String message) {
        return chatConversationService.ensureOwnedConversation(conversationId, currentUserId(), message);
    }

    /** 同步对话响应体：回传后端生成/确认的 conversationId + AI 回复。 */
    public record SyncChatResult(String conversationId, String reply) {
    }
}
