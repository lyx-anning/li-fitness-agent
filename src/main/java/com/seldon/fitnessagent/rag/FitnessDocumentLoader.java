package com.seldon.fitnessagent.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.reader.markdown.MarkdownDocumentReader;
import org.springframework.ai.reader.markdown.config.MarkdownDocumentReaderConfig;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.util.ArrayList;
import java.util.List;

/**
 * 健身知识库文档加载器：从 classpath:document 读取 Markdown，
 * 并按文件名解析健身目标（增肌/减脂/塑形）写入 metadata，供检索过滤使用。
 *
 * @author lyx-anning
 */
@Component
@Slf4j
public class FitnessDocumentLoader {

    public final ResourcePatternResolver resourcePatternResolver;

    private final String documentLocation;

    public FitnessDocumentLoader(ResourcePatternResolver resourcePatternResolver,
                                 @Value("${rag.document-location:classpath:document/*.md}") String documentLocation) {
        this.resourcePatternResolver = resourcePatternResolver;
        this.documentLocation = documentLocation;
    }

    /**
     * 读取 documentLocation 下全部 Markdown 并分块，每块附带 filename/goal metadata。
     *
     * <p>注意：goal 靠文件名魔法截取（要求命名形如《健身知识库 - 增肌篇.md》），新文档命名不符会截取到错字；
     * 新版分块器见 {@link MarkdownChunkLoader}（frontmatter 驱动），本类仅供旧链路对照。
     * 资源读取 IO 异常吞掉返回已加载部分（知识库缺失不阻断应用启动）。
     *
     * @return 带 goal metadata 的文档块列表
     */
    public List<Document> loadMarkDowns() {
        List<Document> allDocument = new ArrayList<>();
        try {
            Resource[] resources = resourcePatternResolver.getResources(documentLocation);
            for (Resource resource : resources) {
                String filename = resource.getFilename();
                // 文件名形如 "健身知识库 - 增肌篇.md"，截取倒数第 6~4 位得到目标 "增肌"
                String goal = filename.substring(filename.length() - 6, filename.length() - 4);
                MarkdownDocumentReaderConfig config = MarkdownDocumentReaderConfig.builder()
                        .withHorizontalRuleCreateDocument(true)
                        .withIncludeBlockquote(false)
                        .withIncludeCodeBlock(false)
                        .withAdditionalMetadata("filename", filename)
                        .withAdditionalMetadata("goal", goal)
                        .build();
                MarkdownDocumentReader markdownDocumentReader = new MarkdownDocumentReader(resource, config);
                List<Document> documents = markdownDocumentReader.get();
                allDocument.addAll(documents);
            }
        } catch (IOException e) {
            log.error("读取 markDown 失败");
        }
        return allDocument;
    }
}
