package com.seldon.fitnessagent.rag;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.ai.document.Document;
import org.springframework.ai.document.DocumentReader;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.ResourcePatternResolver;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.*;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * 面向健身知识库的 Markdown 切分加载器。
 *
 * <p>职责：
 * <ol>
 *     <li>解析 YAML frontmatter，并把文档级信息写入 metadata；</li>
 *     <li>用 H1/H2/H3 标题生成完整 heading path，并写入每个 chunk 的正文前缀；</li>
 *     <li>把 Markdown 表格拆成“一行一个 chunk”，避免表格在 embedding 前被压平；</li>
 *     <li>把 FAQ（H3 以 Q1：开头）切成问答 chunk；</li>
 *     <li>代码/公式块连同前后说明保留，不被正文滑窗切断；</li>
 *     <li>将 policy（Agent 规则、回答模板等）、reference、version 与知识内容分开。</li>
 * </ol>
 *
 * <p>设计约定：
 * <ul>
 *     <li>正文 chunk 目标上限 500 字符；普通知识正文约 300–500 字符，标题前缀另计并会占用总预算；</li>
 *     <li>普通知识 chunk 之间保留约 50 字符的重叠；表格、FAQ 和代码块不做滑窗重叠；</li>
 *     <li>FAQ 问题使用 H3 标题，格式为 {@code ### Q1：问题}；</li>
 *     <li>表格使用标准 GFM 管道表格，前后保留空行；</li>
 *     <li>安全/Agent 规则/回答模板放在标题含“给 Agent 的使用规则”“Agent 回答模板”等的 H2 中。</li>
 * </ul>
 *
 * <p>这类文档通常适合 Java 17 + Spring AI 1.0.x/1.1.x；只依赖 Spring AI 的 Document/DocumentReader
 * 和 Spring Core/Context，不依赖 MarkdownDocumentReader。
 */
@Component
public class MarkdownChunkLoader implements DocumentReader {

    private static final Logger log = LoggerFactory.getLogger(MarkdownChunkLoader.class);

    /** 默认读取 classpath:document 下的全部 Markdown。 */
    public static final String DEFAULT_PATTERN = "classpath:document/*.md";

    private static final int MAX_CHUNK_CHARS = 500;
    private static final int MAX_BODY_CHARS = 450;
    private static final int OVERLAP_CHARS = 50;

    private static final String SCOPE_KNOWLEDGE = "knowledge";
    private static final String SCOPE_POLICY = "policy";
    private static final String SCOPE_REFERENCE = "reference";

    private static final String TYPE_KNOWLEDGE = "knowledge";
    private static final String TYPE_FAQ = "faq";
    private static final String TYPE_TABLE = "table";
    private static final String TYPE_EXAMPLE = "example";
    private static final String TYPE_POLICY = "policy";
    private static final String TYPE_OVERVIEW = "overview";
    private static final String TYPE_REFERENCE = "reference";

    private static final Pattern HEADING = Pattern.compile("^\\s{0,3}(#{1,6})\\s+(.+?)\\s*#*\\s*$");
    private static final Pattern FENCE = Pattern.compile("^\\s{0,3}(```|~~~).*$");
    private static final Pattern HORIZONTAL_RULE = Pattern.compile("^\\s{0,3}(-{3,}|\\*{3,}|_{3,})\\s*$");
    private static final Pattern FAQ_TITLE = Pattern.compile("^Q\\d+[：:].*$");
    private static final Pattern GOAL_IN_FILENAME = Pattern.compile(".*?(减脂|塑形|增肌)(?:篇)?\\.md$");
    private static final Pattern TABLE_ROW = Pattern.compile("^\\s*\\|.*$");
    private static final Pattern TABLE_SEPARATOR_CELL = Pattern.compile("^:?-{3,}:?$");

    private static final Map<String, String> LABEL_TO_GOAL_CODE = Map.of(
            "减脂", "CUT",
            "增肌", "BULK",
            "塑形", "RECOMP"
    );

    private static final Map<String, String> GOAL_CODE_TO_LABEL = Map.of(
            "CUT", "减脂",
            "BULK", "增肌",
            "RECOMP", "塑形"
    );

    private static final Map<String, String> GOAL_CODE_TO_DOC_ID = Map.of(
            "CUT", "fat_loss",
            "BULK", "muscle_gain",
            "RECOMP", "shape"
    );

    private static final Set<String> SUPPORTED_GOAL_CODES = Set.of("CUT", "BULK", "RECOMP");

    private final ResourcePatternResolver resourcePatternResolver;
    private final String pattern;
    private volatile List<Document> cache;

    /**
     * 构造器：Spring 注入时读取 rag.document-location 配置的路径；
     * 测试或自定义场景可直接传入 pattern。
     */
    public MarkdownChunkLoader(ResourcePatternResolver resourcePatternResolver,
                               @Value("${rag.document-location:classpath:document/*.md}") String pattern) {
        this.resourcePatternResolver = Objects.requireNonNull(resourcePatternResolver, "resourcePatternResolver");
        this.pattern = Objects.requireNonNull(pattern, "pattern");
    }

    /**
     * 默认只返回 knowledge chunk，避免把 policy 和参考文献混入向量库。
     */
    @Override
    public List<Document> get() {
        return filterByScope(SCOPE_KNOWLEDGE);
    }

    /**
     * 保留原项目的方法名；默认行为与 {@link #get()} 一致。
     */
    public List<Document> loadMarkDowns() {
        return get();
    }

    public List<Document> loadKnowledgeDocuments() {
        return filterByScope(SCOPE_KNOWLEDGE);
    }

    /**
     * 返回安全声明、Agent 使用规则、回答模板等 policy chunk，供 system prompt / 安全层使用。
     */
    public List<Document> loadPolicyDocuments() {
        return filterByScope(SCOPE_POLICY);
    }

    public List<Document> loadReferenceDocuments() {
        return filterByScope(SCOPE_REFERENCE);
    }

    public List<Document> loadAllDocuments() {
        return List.copyOf(all());
    }

    /**
     * 资源或文档变更后调用，下次加载重新解析。
     */
    public void refresh() {
        this.cache = null;
    }

    private List<Document> filterByScope(String scope) {
        return all().stream()
                .filter(document -> scope.equals(document.getMetadata().get("index_scope")))
                .collect(Collectors.toList());
    }

    private List<Document> all() {
        List<Document> local = this.cache;
        if (local == null) {
            synchronized (this) {
                local = this.cache;
                if (local == null) {
                    local = doLoad();
                    this.cache = local;
                }
            }
        }
        return local;
    }

    private List<Document> doLoad() {
        List<Document> documents = new ArrayList<>();
        Resource[] resources;
        try {
            resources = this.resourcePatternResolver.getResources(this.pattern);
        }
        catch (IOException e) {
            throw new IllegalStateException("读取 Markdown 资源失败: " + this.pattern, e);
        }

        List<Resource> sorted = new ArrayList<>(Arrays.asList(resources));
        sorted.sort(Comparator.comparing(resource -> Objects.toString(resource.getFilename(), "")));

        for (Resource resource : sorted) {
            String filename = resource.getFilename();
            try (InputStream inputStream = resource.getInputStream()) {
                String raw = new String(inputStream.readAllBytes(), StandardCharsets.UTF_8);
                documents.addAll(parseResource(raw, filename));
            }
            catch (Exception e) {
                log.error("解析 Markdown 失败: {}", filename, e);
                throw new IllegalStateException("解析 Markdown 失败: " + filename, e);
            }
        }

        log.info("MarkdownChunkLoader 从 {} 个 Markdown 文件加载了 {} 个 chunk", sorted.size(), documents.size());
        return List.copyOf(documents);
    }

    private List<Document> parseResource(String raw, String filename) {
        FrontMatter frontMatter = parseFrontMatter(raw);
        List<Section> sections = parseSections(frontMatter.body);

        String firstH1 = sections.stream()
                .filter(section -> section.level == 1)
                .map(section -> section.title)
                .findFirst()
                .orElse("");

        String documentTitle = firstNonBlank(frontMatter.title, firstH1, stripMdExtension(filename));
        String goalLabel = firstNonBlank(
                frontMatter.goalLabel,
                labelFromGoalCode(frontMatter.goal),
                labelFromFilename(filename),
                "未知"
        );
        String goalCode = normalizeGoalCode(frontMatter.goal, goalLabel);
        String docId = firstNonBlank(
                frontMatter.docId,
                GOAL_CODE_TO_DOC_ID.get(goalCode),
                "doc_" + sha256(documentTitle).substring(0, 10)
        );

        Map<String, Object> baseMetadata = new LinkedHashMap<>();
        baseMetadata.put("doc_id", docId);
        baseMetadata.put("doc_title", documentTitle);
        baseMetadata.put("goal", goalCode);
        baseMetadata.put("goal_label", goalLabel);
        baseMetadata.put("category", firstNonBlank(frontMatter.category, "健身知识库"));
        baseMetadata.put("source_file", firstNonBlank(filename, ""));
        baseMetadata.put("source_type", "markdown");
        baseMetadata.put("version", firstNonBlank(frontMatter.version, "1.0"));
        baseMetadata.put("updated_at", firstNonBlank(frontMatter.updated));
        baseMetadata.put("audience", firstNonBlank(frontMatter.audience));
        baseMetadata.put("tags", firstNonBlank(frontMatter.tags));
        baseMetadata.put("language", "zh");

        List<Document> documents = new ArrayList<>();
        for (Section section : sections) {
            if (section.body == null || section.body.isBlank()) {
                continue;
            }
            switch (section.type) {
                case OVERVIEW -> addSimpleChunks(documents, section, baseMetadata, TYPE_OVERVIEW, SCOPE_POLICY, null);
                case POLICY -> addSimpleChunks(documents, section, baseMetadata, TYPE_POLICY, SCOPE_POLICY, null);
                case REFERENCE -> addReferenceChunks(documents, section, baseMetadata);
                case FAQ -> addSimpleChunks(
                        documents,
                        section,
                        baseMetadata,
                        TYPE_FAQ,
                        SCOPE_KNOWLEDGE,
                        questionFromTitle(section.title)
                );
                case KNOWLEDGE -> addKnowledgeChunks(documents, section, baseMetadata);
                case VERSION -> {
                    // 版本记录属于元数据，不进入知识库。
                }
                default -> {
                    // 不会发生；保留给未来扩展。
                }
            }
        }
        return documents;
    }

    private void addSimpleChunks(List<Document> documents,
                                 Section section,
                                 Map<String, Object> baseMetadata,
                                 String chunkType,
                                 String scope,
                                 String question) {
        String prefix = prefix(section);
        int bodyLimit = bodyLimit(prefix.length());
        List<String> parts = splitNarrative(section.body, bodyLimit, OVERLAP_CHARS);
        int partNumber = 1;
        for (String part : parts) {
            addChunk(
                    documents,
                    baseMetadata,
                    section,
                    prefix,
                    part,
                    chunkType,
                    scope,
                    question,
                    false,
                    null,
                    null,
                    partNumber++
            );
        }
    }

    private void addReferenceChunks(List<Document> documents,
                                    Section section,
                                    Map<String, Object> baseMetadata) {
        String prefix = prefix(section);
        int bodyLimit = bodyLimit(prefix.length());
        List<String> items = splitReferenceItems(section.body);
        int partNumber = 1;
        for (String item : items) {
            for (String itemPart : splitNarrative(item, bodyLimit, 0)) {
                addChunk(
                        documents,
                        baseMetadata,
                        section,
                        prefix,
                        itemPart,
                        TYPE_REFERENCE,
                        SCOPE_REFERENCE,
                        null,
                        false,
                        null,
                        null,
                        partNumber++
                );
            }
        }
    }

    private List<String> splitReferenceItems(String body) {
        List<String> items = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String line : body.split("\n", -1)) {
            if (line.matches("^\\d+\\.\\s+.*")) {
                if (!current.isEmpty()) {
                    items.add(current.toString().trim());
                    current.setLength(0);
                }
            }
            if (!current.isEmpty()) {
                current.append('\n');
            }
            current.append(line);
        }
        if (!current.isEmpty()) {
            items.add(current.toString().trim());
        }
        return items;
    }

    private void addKnowledgeChunks(List<Document> documents,
                                    Section section,
                                    Map<String, Object> baseMetadata) {
        String prefix = prefix(section);
        int bodyLimit = bodyLimit(prefix.length());
        List<Block> blocks = parseBlocks(section.body);
        if (blocks.isEmpty()) {
            return;
        }

        List<Block> narrative = new ArrayList<>();
        boolean[] used = new boolean[blocks.size()];

        for (int i = 0; i < blocks.size(); i++) {
            if (used[i]) {
                continue;
            }
            Block block = blocks.get(i);

            if (block.type == BlockType.TABLE) {
                flushNarrative(documents, narrative, baseMetadata, section, prefix, bodyLimit);
                addTableChunks(documents, block, baseMetadata, section, prefix, bodyLimit);
                used[i] = true;
                continue;
            }

            if (block.type == BlockType.CODE) {
                Block previous = null;
                if (!narrative.isEmpty()) {
                    Block last = narrative.get(narrative.size() - 1);
                    if (last.type == BlockType.PARAGRAPH
                            && last.text.length() + block.text.length() + 2 <= bodyLimit) {
                        previous = last;
                        narrative.remove(narrative.size() - 1);
                    }
                }

                flushNarrative(documents, narrative, baseMetadata, section, prefix, bodyLimit);

                Block next = null;
                if (i + 1 < blocks.size() && !used[i + 1] && blocks.get(i + 1).type == BlockType.PARAGRAPH) {
                    Block candidate = blocks.get(i + 1);
                    int estimated = block.text.length()
                            + (previous == null ? 0 : previous.text.length() + 2)
                            + candidate.text.length() + 2;
                    if (estimated <= bodyLimit) {
                        next = candidate;
                        used[i + 1] = true;
                    }
                }

                StringBuilder body = new StringBuilder();
                if (previous != null) {
                    body.append(previous.text).append("\n\n");
                }
                body.append(block.text);
                if (next != null) {
                    body.append("\n\n").append(next.text);
                }

                addChunk(
                        documents,
                        baseMetadata,
                        section,
                        prefix,
                        body.toString(),
                        TYPE_EXAMPLE,
                        SCOPE_KNOWLEDGE,
                        null,
                        true,
                        null,
                        null,
                        1
                );
                used[i] = true;
                continue;
            }

            narrative.add(block);
        }

        flushNarrative(documents, narrative, baseMetadata, section, prefix, bodyLimit);
    }

    private void flushNarrative(List<Document> documents,
                                List<Block> narrative,
                                Map<String, Object> baseMetadata,
                                Section section,
                                String prefix,
                                int bodyLimit) {
        if (narrative.isEmpty()) {
            return;
        }
        String joined = narrative.stream()
                .map(block -> block.text)
                .filter(text -> text != null && !text.isBlank())
                .collect(Collectors.joining("\n\n"));
        narrative.clear();
        if (joined.isBlank()) {
            return;
        }

        List<String> parts = splitNarrative(joined, bodyLimit, OVERLAP_CHARS);
        int partNumber = 1;
        for (String part : parts) {
            addChunk(
                    documents,
                    baseMetadata,
                    section,
                    prefix,
                    part,
                    TYPE_KNOWLEDGE,
                    SCOPE_KNOWLEDGE,
                    null,
                    false,
                    null,
                    null,
                    partNumber++
            );
        }
    }

    private void addTableChunks(List<Document> documents,
                                Block block,
                                Map<String, Object> baseMetadata,
                                Section section,
                                String prefix,
                                int bodyLimit) {
        TableData table = parseTable(block.tableLines);
        if (table.rows.isEmpty()) {
            return;
        }

        String headers = String.join("；", table.headers);
        int rowNumber = 1;
        for (List<String> row : table.rows) {
            String rowText = toRowText(table.headers, row);
            if (rowText.isBlank()) {
                rowNumber++;
                continue;
            }
            List<String> parts = splitNarrative(rowText, bodyLimit, 0);
            int partNumber = 1;
            for (String part : parts) {
                addChunk(
                        documents,
                        baseMetadata,
                        section,
                        prefix,
                        part,
                        TYPE_TABLE,
                        SCOPE_KNOWLEDGE,
                        null,
                        false,
                        headers,
                        rowNumber,
                        partNumber++
                );
            }
            rowNumber++;
        }
    }

    private void addChunk(List<Document> documents,
                          Map<String, Object> baseMetadata,
                          Section section,
                          String prefix,
                          String body,
                          String chunkType,
                          String scope,
                          String question,
                          boolean hasCode,
                          String tableHeaders,
                          Integer tableRow,
                          int partNumber) {
        if (body == null || body.isBlank()) {
            return;
        }
        String finalText = prefix + body.trim();
        String docId = Objects.toString(baseMetadata.get("doc_id"), "unknown");

        Map<String, Object> metadata = new LinkedHashMap<>(baseMetadata);
        metadata.put("heading_path", section.headingPath);
        metadata.put("section", section.title);
        metadata.put("heading_level", section.level);
        metadata.put("chunk_type", chunkType);
        metadata.put("index_scope", scope);
        metadata.put("has_code", hasCode);
        metadata.put("char_count", finalText.length());
        if (question != null && !question.isBlank()) {
            metadata.put("question", question);
        }
        if (tableHeaders != null && !tableHeaders.isBlank()) {
            metadata.put("table_headers", tableHeaders);
        }
        if (tableRow != null) {
            metadata.put("table_row", tableRow);
        }
        if (partNumber > 1) {
            metadata.put("part", partNumber);
        }

        String hashInput = section.headingPath
                + "|" + chunkType
                + "|" + (tableRow == null ? "0" : tableRow)
                + "|" + partNumber
                + "|" + finalText;

        String chunkId = docId + "-" + sha256(hashInput).substring(0, 20);
        metadata.put("chunk_id", chunkId);

// PgVectorStore 要求 Document id 是合法 UUID
        String documentId = UUID.nameUUIDFromBytes(
                chunkId.getBytes(StandardCharsets.UTF_8)
        ).toString();

        metadata.put("document_id", documentId);
        documents.add(new Document(documentId, finalText, metadata));
    }

    private List<Block> parseBlocks(String body) {
        List<Block> blocks = new ArrayList<>();
        String[] lines = body.split("\n", -1);
        int index = 0;

        while (index < lines.length) {
            String line = lines[index];
            String trimmed = line.trim();
            if (trimmed.isEmpty()) {
                index++;
                continue;
            }

            if (FENCE.matcher(line).matches()) {
                String fence = trimmed.startsWith("```") ? "```" : "~~~";
                StringBuilder code = new StringBuilder();
                index++;
                while (index < lines.length && !lines[index].trim().startsWith(fence)) {
                    if (!code.isEmpty()) {
                        code.append('\n');
                    }
                    code.append(lines[index]);
                    index++;
                }
                if (index < lines.length) {
                    index++;
                }
                blocks.add(Block.code(code.toString().trim()));
                continue;
            }

            if (isTableStart(lines, index)) {
                List<String> tableLines = new ArrayList<>();
                while (index < lines.length && TABLE_ROW.matcher(lines[index]).matches()) {
                    tableLines.add(lines[index]);
                    index++;
                }
                blocks.add(Block.table(tableLines));
                continue;
            }

            if (trimmed.startsWith(">")) {
                StringBuilder quote = new StringBuilder();
                while (index < lines.length && lines[index].trim().startsWith(">")) {
                    String quoted = lines[index].trim().substring(1).trim();
                    if (!quoted.isEmpty()) {
                        if (!quote.isEmpty()) {
                            quote.append('\n');
                        }
                        quote.append(quoted);
                    }
                    index++;
                }
                blocks.add(Block.blockquote(quote.toString().trim()));
                continue;
            }

            StringBuilder paragraph = new StringBuilder();
            while (index < lines.length) {
                String current = lines[index];
                String currentTrimmed = current.trim();
                if (currentTrimmed.isEmpty()
                        || FENCE.matcher(current).matches()
                        || isTableStart(lines, index)
                        || currentTrimmed.startsWith(">")) {
                    break;
                }
                if (!paragraph.isEmpty()) {
                    paragraph.append('\n');
                }
                paragraph.append(current);
                index++;
            }
            if (!paragraph.isEmpty()) {
                blocks.add(Block.paragraph(paragraph.toString().trim()));
            }
        }
        return blocks;
    }

    private TableData parseTable(List<String> lines) {
        if (lines == null || lines.size() < 2) {
            return new TableData(List.of(), new ArrayList<>());
        }
        List<String> headers = splitTableCells(lines.get(0));
        List<List<String>> rows = new ArrayList<>();
        for (int i = 2; i < lines.size(); i++) {
            List<String> cells = splitTableCells(lines.get(i));
            if (cells.isEmpty() || cells.stream().allMatch(String::isBlank)) {
                continue;
            }
            rows.add(cells);
        }
        return new TableData(headers, rows);
    }

    private String toRowText(List<String> headers, List<String> row) {
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < headers.size(); i++) {
            String header = headers.get(i);
            if (header == null || header.isBlank() || i >= row.size()) {
                continue;
            }
            String value = row.get(i).trim();
            if (value.isEmpty()) {
                continue;
            }
            if (!text.isEmpty()) {
                text.append('；');
            }
            text.append(header.trim()).append('：').append(value);
        }
        return text.toString();
    }

    private boolean isTableStart(String[] lines, int index) {
        if (index < 0 || index + 1 >= lines.length) {
            return false;
        }
        if (!TABLE_ROW.matcher(lines[index]).matches()) {
            return false;
        }
        return isTableSeparator(lines[index + 1]);
    }

    private boolean isTableSeparator(String line) {
        String trimmed = line.trim();
        if (!trimmed.contains("|")) {
            return false;
        }
        List<String> cells = splitTableCells(trimmed);
        if (cells.isEmpty()) {
            return false;
        }
        for (String cell : cells) {
            if (!TABLE_SEPARATOR_CELL.matcher(cell).matches()) {
                return false;
            }
        }
        return true;
    }

    private List<String> splitTableCells(String line) {
        String value = line.trim();
        if (value.startsWith("|")) {
            value = value.substring(1);
        }
        if (value.endsWith("|")) {
            value = value.substring(0, value.length() - 1);
        }
        List<String> cells = new ArrayList<>();
        for (String cell : value.split("\\|", -1)) {
            cells.add(cell.trim().replace("<br>", "；").replace("<br/>", "；"));
        }
        return cells;
    }

    private List<Section> parseSections(String body) {
        List<Section> sections = new ArrayList<>();
        Deque<Heading> stack = new LinkedList<>();
        List<String> currentLines = new ArrayList<>();
        Section current = null;
        boolean inFence = false;

        String[] lines = body.split("\n", -1);
        for (String line : lines) {
            if (FENCE.matcher(line).matches()) {
                inFence = !inFence;
                if (current != null) {
                    currentLines.add(line);
                }
                continue;
            }
            if (!inFence) {
                if (HORIZONTAL_RULE.matcher(line).matches()) {
                    continue;
                }
                Matcher headingMatcher = HEADING.matcher(line);
                if (headingMatcher.matches()) {
                    if (current != null) {
                        current.body = String.join("\n", currentLines).trim();
                        sections.add(current);
                    }
                    int level = headingMatcher.group(1).length();
                    String title = headingMatcher.group(2).trim();
                    while (!stack.isEmpty() && stack.peekLast().level >= level) {
                        stack.removeLast();
                    }
                    stack.addLast(new Heading(level, title));
                    String headingPath = stack.stream()
                            .map(item -> item.title)
                            .collect(Collectors.joining(" > "));
                    current = new Section(
                            level,
                            title,
                            headingPath,
                            classifySection(level, title)
                    );
                    currentLines = new ArrayList<>();
                    continue;
                }
            }
            if (current != null) {
                currentLines.add(line);
            }
        }

        if (current != null) {
            current.body = String.join("\n", currentLines).trim();
            sections.add(current);
        }
        return sections;
    }

    private SectionType classifySection(int level, String title) {
        if (level == 1) {
            return SectionType.OVERVIEW;
        }
        String value = title == null ? "" : title.trim();
        if (value.contains("给 Agent 的使用规则")
                || value.contains("Agent 使用规则")
                || value.contains("Agent 回答模板")
                || value.contains("回答模板与边界")) {
            return SectionType.POLICY;
        }
        if (value.contains("主要参考来源") || value.equals("参考来源")) {
            return SectionType.REFERENCE;
        }
        if (value.contains("版本记录") || value.contains("版本历史")) {
            return SectionType.VERSION;
        }
        if (FAQ_TITLE.matcher(value).matches()) {
            return SectionType.FAQ;
        }
        return SectionType.KNOWLEDGE;
    }

    private String prefix(Section section) {
        return "【" + section.headingPath + "】";
    }

    private int bodyLimit(int prefixLength) {
        return Math.max(150, Math.min(MAX_BODY_CHARS, MAX_CHUNK_CHARS - prefixLength));
    }

    /**
     * 按字符数滑动切分，只用于非表格、非代码的正文。
     * 优先在中文句末标点/换行处结束，并保留指定字符数的重叠。
     */
    private List<String> splitNarrative(String text, int maxChars, int overlapChars) {
        List<String> chunks = new ArrayList<>();
        if (text == null) {
            return chunks;
        }
        String value = text.trim();
        if (value.isEmpty()) {
            return chunks;
        }
        if (value.length() <= maxChars) {
            chunks.add(value);
            return chunks;
        }

        int length = value.length();
        int start = 0;
        while (start < length) {
            int end = Math.min(start + maxChars, length);
            if (end < length) {
                int searchFrom = start + Math.max(120, maxChars * 2 / 3);
                int boundary = findSentenceBoundary(value, searchFrom, end);
                if (boundary > start) {
                    end = boundary;
                }
            }

            String chunk = value.substring(start, end).trim();
            if (!chunk.isEmpty()) {
                chunks.add(chunk);
            }
            if (end >= length) {
                break;
            }
            int nextStart = Math.max(start + 1, end - overlapChars);
            while (nextStart < length && Character.isWhitespace(value.charAt(nextStart))) {
                nextStart++;
            }
            start = nextStart;
        }
        return chunks;
    }

    private int findSentenceBoundary(String text, int from, int end) {
        for (int i = end - 1; i >= from; i--) {
            char c = text.charAt(i);
            if (c == '。' || c == '！' || c == '？' || c == '；' || c == '\n') {
                return i + 1;
            }
        }
        return -1;
    }

    private FrontMatter parseFrontMatter(String raw) {
        String normalized = raw.replace("\r\n", "\n").replace('\r', '\n');
        if (normalized.startsWith("\uFEFF")) {
            normalized = normalized.substring(1);
        }

        String[] lines = normalized.split("\n", -1);
        if (lines.length == 0 || !"---".equals(lines[0].trim())) {
            return new FrontMatter(new HashMap<>(), List.of(), normalized);
        }

        int closing = -1;
        for (int i = 1; i < lines.length; i++) {
            if ("---".equals(lines[i].trim())) {
                closing = i;
                break;
            }
        }
        if (closing < 0) {
            return new FrontMatter(new HashMap<>(), List.of(), normalized);
        }

        String yaml = String.join("\n", Arrays.copyOfRange(lines, 1, closing));
        String body = String.join("\n", Arrays.copyOfRange(lines, closing + 1, lines.length));
        Map<String, String> values = new HashMap<>();
        List<String> tags = new ArrayList<>();
        boolean inTags = false;

        for (String line : yaml.split("\n", -1)) {
            String trimmed = line.trim();
            if (trimmed.isEmpty() || trimmed.startsWith("#")) {
                continue;
            }
            if (inTags && trimmed.startsWith("- ")) {
                tags.add(unquote(trimmed.substring(2)));
                continue;
            }
            int colon = line.indexOf(':');
            if (colon < 0) {
                continue;
            }
            String key = line.substring(0, colon).trim();
            String value = unquote(line.substring(colon + 1).trim());
            inTags = "tags".equals(key) && value.isEmpty();
            if ("tags".equals(key) && !value.isEmpty()) {
                parseInlineTags(value, tags);
            }
            else {
                values.put(key, value);
            }
        }

        return new FrontMatter(values, tags, body);
    }

    private void parseInlineTags(String value, List<String> tags) {
        String cleaned = value.trim();
        if (cleaned.startsWith("[") && cleaned.endsWith("]")) {
            cleaned = cleaned.substring(1, cleaned.length() - 1);
        }
        for (String tag : cleaned.split(",")) {
            String normalized = unquote(tag.trim());
            if (!normalized.isEmpty()) {
                tags.add(normalized);
            }
        }
    }

    private String unquote(String value) {
        String trimmed = value == null ? "" : value.trim();
        if (trimmed.length() >= 2) {
            char first = trimmed.charAt(0);
            char last = trimmed.charAt(trimmed.length() - 1);
            if ((first == '"' && last == '"') || (first == '\'' && last == '\'')) {
                trimmed = trimmed.substring(1, trimmed.length() - 1);
            }
        }
        return trimmed.replace("\\\"", "\"").replace("\\'", "'");
    }

    private String labelFromGoalCode(String value) {
        if (value == null) {
            return "";
        }
        return GOAL_CODE_TO_LABEL.getOrDefault(value.trim().toUpperCase(Locale.ROOT), "");
    }

    private String labelFromFilename(String filename) {
        if (filename == null) {
            return "";
        }
        Matcher matcher = GOAL_IN_FILENAME.matcher(filename);
        return matcher.matches() ? matcher.group(1) : "";
    }

    private String normalizeGoalCode(String rawGoal, String goalLabel) {
        if (rawGoal != null) {
            String candidate = rawGoal.trim().toUpperCase(Locale.ROOT);
            if (SUPPORTED_GOAL_CODES.contains(candidate)) {
                return candidate;
            }
            String byLabel = LABEL_TO_GOAL_CODE.get(rawGoal.trim());
            if (byLabel != null) {
                return byLabel;
            }
        }
        String byLabel = LABEL_TO_GOAL_CODE.get(goalLabel);
        return byLabel == null ? "UNKNOWN" : byLabel;
    }

    private String questionFromTitle(String title) {
        if (title == null) {
            return "";
        }
        return title.replaceFirst("^Q\\d+[：:]\\s*", "").trim();
    }

    private String stripMdExtension(String filename) {
        if (filename == null) {
            return "";
        }
        return filename.replaceFirst("(?i)\\.md$", "");
    }

    private String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value.trim();
            }
        }
        return "";
    }

    private String sha256(String value) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            byte[] bytes = digest.digest(value.getBytes(StandardCharsets.UTF_8));
            StringBuilder builder = new StringBuilder(bytes.length * 2);
            for (byte aByte : bytes) {
                builder.append(String.format("%02x", aByte & 0xff));
            }
            return builder.toString();
        }
        catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("当前 JVM 不支持 SHA-256", e);
        }
    }

    private enum SectionType {
        OVERVIEW,
        KNOWLEDGE,
        FAQ,
        POLICY,
        REFERENCE,
        VERSION
    }

    private enum BlockType {
        PARAGRAPH,
        CODE,
        TABLE,
        BLOCKQUOTE
    }

    private static final class Heading {

        private final int level;
        private final String title;

        private Heading(int level, String title) {
            this.level = level;
            this.title = title;
        }
    }

    private static final class Section {

        private final int level;
        private final String title;
        private final String headingPath;
        private final SectionType type;
        private String body = "";

        private Section(int level, String title, String headingPath, SectionType type) {
            this.level = level;
            this.title = title;
            this.headingPath = headingPath;
            this.type = type;
        }
    }

    private static final class Block {

        private final BlockType type;
        private final String text;
        private final List<String> tableLines;

        private Block(BlockType type, String text, List<String> tableLines) {
            this.type = type;
            this.text = text;
            this.tableLines = tableLines;
        }

        private static Block paragraph(String text) {
            return new Block(BlockType.PARAGRAPH, text, List.of());
        }

        private static Block code(String text) {
            return new Block(BlockType.CODE, text, List.of());
        }

        private static Block table(List<String> lines) {
            return new Block(BlockType.TABLE, "", lines);
        }

        private static Block blockquote(String text) {
            return new Block(BlockType.BLOCKQUOTE, text, List.of());
        }
    }

    private static final class TableData {

        private final List<String> headers;
        private final List<List<String>> rows;

        private TableData(List<String> headers, List<List<String>> rows) {
            this.headers = headers;
            this.rows = rows;
        }
    }

    private static final class FrontMatter {

        private final String docId;
        private final String title;
        private final String category;
        private final String goal;
        private final String goalLabel;
        private final String version;
        private final String updated;
        private final String audience;
        private final String tags;
        private final String body;

        private FrontMatter(Map<String, String> values, List<String> tagList, String body) {
            this.docId = values.getOrDefault("doc_id", "");
            this.title = values.getOrDefault("title", "");
            this.category = values.getOrDefault("category", "");
            this.goal = values.getOrDefault("goal", "");
            this.goalLabel = values.getOrDefault("goal_label", "");
            this.version = values.getOrDefault("version", "");
            this.updated = values.getOrDefault("updated", "");
            this.audience = values.getOrDefault("audience", "");
            this.tags = String.join(",", tagList);
            this.body = body;
        }
    }
}
