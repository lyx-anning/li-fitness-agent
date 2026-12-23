package com.seldon.fitnessagent.tool;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import cn.hutool.core.util.StrUtil;
import org.springframework.ai.document.Document;
import org.springframework.ai.tool.annotation.Tool;
import org.springframework.ai.tool.annotation.ToolParam;
import org.springframework.ai.vectorstore.SearchRequest;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.ai.vectorstore.filter.Filter;
import org.springframework.ai.vectorstore.filter.FilterExpressionBuilder;

import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.stream.Collectors;

/**
 * 本地健身知识库检索工具：供 Agent 在 ReAct 循环中按需检索训练与营养知识。
 *
 * @author lyx-anning
 */
@Component
public class KnowledgeSearchTool {

    /** 目标归一：模型传入的中文/英文码 → 灌库时 metadata.goal 存的英文码（CUT/BULK/RECOMP）。 */
    private static final Map<String, String> GOAL_TO_CODE = Map.of(
            "减脂", "CUT", "增肌", "BULK", "塑形", "RECOMP",
            "CUT", "CUT", "BULK", "BULK", "RECOMP", "RECOMP");

    private final VectorStore vectorStore;

    public KnowledgeSearchTool(@Qualifier("pgVectorVectorStore") VectorStore vectorStore) {
        this.vectorStore = vectorStore;
    }

    @Tool(name = "Knowledge Search Tool", description = """
            Search the local fitness knowledge base for training and nutrition guidance.
            Prefer this tool before creating training plans. Supports optional goal filtering.
            """)
    public String searchKnowledge(
            @ToolParam(description = "Search query, e.g. 减脂期的有氧安排与热量缺口") String query,
            @ToolParam(description = "Optional fitness goal filter: 减脂 / 增肌 / 塑形", required = false) String goal) {
        try {
            SearchRequest.Builder builder = SearchRequest.builder()
                    .query(query)
                    .topK(3)
                    .similarityThreshold(0.5);
            if (StrUtil.isNotBlank(goal)) {
                // 灌库时 metadata.goal 存的是英文码(CUT/BULK/RECOMP)，goal_label 才是中文；
                // 模型传的是中文目标，需归一成英文码再过滤，否则 eq("goal","减脂") 永远匹配不到
                String code = GOAL_TO_CODE.get(goal.trim().toUpperCase(Locale.ROOT));
                FilterExpressionBuilder fb = new FilterExpressionBuilder();
                Filter.Expression expression = (code != null
                        ? fb.eq("goal", code)
                        : fb.eq("goal_label", goal.trim())).build();
                builder.filterExpression(expression);
            }
            List<Document> documents = vectorStore.similaritySearch(builder.build());
            if (documents == null || documents.isEmpty()) {
                return "知识库中未检索到相关内容，可更换关键词重试或使用联网搜索。";
            }
            return documents.stream()
                    .map(Document::getText)
                    .collect(Collectors.joining("\n\n---\n\n"));
        } catch (Exception e) {
            return "Error searching fitness knowledge base: " + e.getMessage();
        }
    }
}
