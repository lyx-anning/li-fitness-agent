package com.seldon.fitnessagent.rag;

import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.document.Document;
import org.springframework.ai.model.transformer.KeywordMetadataEnricher;
import org.springframework.ai.model.transformer.SummaryMetadataEnricher;
import org.springframework.stereotype.Component;

import java.util.List;

/**
 * 文档元数据增强器（灌库前处理）：用 LLM 给文档块补充关键词 / 上下文摘要 metadata，
 * 提升检索命中后的上下文可读性。两步都会额外产生 DashScope 调用，按配额选择性启用。
 *
 * @author lyx-anning
 * @title: MyDocumentEnricher
 * @date 2026/9/1615:28
 */
@Component
public class MyDocumentEnricher {

    private ChatModel chatModel;

    public MyDocumentEnricher(ChatModel dashScopeChatModel) {
        this.chatModel = dashScopeChatModel;
    }

    /**
     * 关键词增强：每块由 LLM 提取 5 个关键词写入 metadata.explanation。
     * 注：下方 template 是预设的中文化提示词，当前 KeywordMetadataEnricher 1.0 不支持
     * 自定义模板并未被使用，仅作意图备忘；若升级支持后可接回，避免英文关键词混入。
     */
    public List<Document> enrichByKeyword(List<Document> documents) {
        String template = """
            {context_str}
            从上面这段文本，提取5个中文关键词，只输出中文，用英文逗号分隔。
            不要翻译，不要解释，不要输出英文。关键词：
            """;
        KeywordMetadataEnricher keywordMetadataEnricher = new KeywordMetadataEnricher(chatModel, 5);
        return keywordMetadataEnricher.apply(documents);
    }

    /** 摘要增强：为每块生成当前/前一块/后一块三段上下文摘要存 metadata，缓解分块断头效应 */
    public List<Document> enrichBySummary(List<Document> documents) {
        SummaryMetadataEnricher summaryMetadataEnricher = new SummaryMetadataEnricher(chatModel, List.of(SummaryMetadataEnricher.SummaryType.CURRENT, SummaryMetadataEnricher.SummaryType.PREVIOUS, SummaryMetadataEnricher.SummaryType.NEXT));
        return summaryMetadataEnricher.apply(documents);
    }

}
