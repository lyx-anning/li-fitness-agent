package com.seldon.fitnessagent.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.document.Document;
import org.springframework.ai.vectorstore.VectorStore;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
/**
 * RAG 灌库服务：把 resources/document 下的健身知识 Markdown 分块、向量化后写入 pgvector。
 *
 * <p>触发时机：启动时由 {@link FitnessRagIndexRunner} 按 rag.auto-index-on-startup 调用，
 * 或由管理端 /rag/reindex 手动触发。仅在 rag.enable=true 时装载。
 * 向量化走 DashScope embedding API，故内置批间延时与限流重试保护 2C2G 单机配额。
 *
 * @author lyx-anning
 * @title: FitnessRagIndexService
 * @date 2026/09/1522:06
 */

@Slf4j
@Service
@ConditionalOnProperty(name = "rag.enable", havingValue = "true")
public class FitnessRagIndexService {

    private final MarkdownChunkLoader markdownChunkLoader;
    private final VectorStore pgVectorVectorStore;
    private final JdbcTemplate jdbcTemplate;
    private final AtomicBoolean running = new AtomicBoolean(false);

    @Value("${rag.index.batch-size:5}")
    private int batchSize;

    @Value("${rag.index.batch-delay-ms:1000}")
    private long batchDelayMs;

    public FitnessRagIndexService(
            MarkdownChunkLoader markdownChunkLoader,
            @Qualifier("pgVectorVectorStore") VectorStore pgVectorVectorStore,
            JdbcTemplate jdbcTemplate) {
        this.markdownChunkLoader = markdownChunkLoader;
        this.pgVectorVectorStore = pgVectorVectorStore;
        this.jdbcTemplate = jdbcTemplate;
    }

    /**
     * 灌库入口（CAS 防重入）：并发调用时后到者直接返回 skipped，不会双跑。
     *
     * <p>幂等策略：库内已有向量且 force=false 时跳过；force=true 时先 TRUNCATE
     * vector_store 再全量重建（文档分块/元数据变更后用）。
     * 按 rag.index.batch-size 分批写入，批间隔 rag.index.batch-delay-ms 降低限流概率。
     *
     * @param force 是否清空重建
     * @return 本次灌库结果快照
     */
    public IndexResult index(boolean force) {
        if (!running.compareAndSet(false, true)) {
            return new IndexResult(0, 0, 0, true, "indexing already running");
        }

        try {
            long existing = countVectors();

            if (existing > 0 && !force) {
                return new IndexResult((int) existing, 0, existing, true, "already indexed");
            }

            if (force && existing > 0) {
                jdbcTemplate.execute("TRUNCATE TABLE public.vector_store");
                log.warn("已清空 public.vector_store，开始重新灌库");
            }

            List<Document> documents = markdownChunkLoader.loadMarkDowns();
            int size = Math.max(1, batchSize);
            int added = 0;

            for (int i = 0; i < documents.size(); i += size) {
                int end = Math.min(i + size, documents.size());
                List<Document> batch = documents.subList(i, end);
                addWithRetry(batch);
                added += batch.size();
                log.info("RAG 灌库进度: {}/{}", added, documents.size());

                if (end < documents.size() && batchDelayMs > 0) {
                    sleep(batchDelayMs);
                }
            }

            return new IndexResult(documents.size(), added, existing, false, "indexed");
        }
        finally {
            running.set(false);
        }
    }

    /**
     * 单批写入，命中 DashScope 限流时指数退避重试（2s/4s/8s），最多 3 次；
     * 非限流异常或重试耗尽直接抛出，由调用方感知失败。
     */
    private void addWithRetry(List<Document> batch) {
        int attempt = 0;
        while (true) {
            try {
                pgVectorVectorStore.add(batch);
                return;
            }
            catch (RuntimeException e) {
                if (!isRateLimit(e) || attempt >= 3) {
                    throw e;
                }
                attempt++;
                long waitMs = 1000L * (1L << attempt);
                log.warn("DashScope 限流，等待 {} ms 后重试 {}/3", waitMs, attempt);
                sleep(waitMs);
            }
        }
    }

    /** 遍历异常链判断是否为 DashScope 限流（429 / Throttling / RateQuota 关键词） */
    private boolean isRateLimit(Throwable throwable) {
        Throwable current = throwable;
        while (current != null) {
            String message = current.getMessage();
            if (message != null && (message.contains("429")
                    || message.contains("Throttling")
                    || message.contains("RateQuota"))) {
                return true;
            }
            current = current.getCause();
        }
        return false;
    }

    /** 统计库内已有向量数；表不存在/查询失败按 0 处理（首次启动建表前表不存在属正常场景） */
    private long countVectors() {
        try {
            Long count = jdbcTemplate.queryForObject(
                    "SELECT count(*) FROM public.vector_store", Long.class);
            return count == null ? 0 : count;
        }
        catch (DataAccessException e) {
            log.warn("查询 vector_store 数量失败，按 0 处理: {}", e.getMessage());
            return 0;
        }
    }

    /** 休眠指定毫秒；被中断时恢复中断位并中止灌库流程 */
    private void sleep(long millis) {
        try {
            Thread.sleep(millis);
        }
        catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new IllegalStateException("RAG 灌库被中断", e);
        }
    }

    /**
     * 灌库结果快照。
     *
     * @param total          本次解析出的文档块总数
     * @param added          实际写入向量库的块数
     * @param existingBefore 灌库前库内已有向量数
     * @param skipped        是否因重入保护或已灌过而跳过
     * @param message        结果描述
     */
    public record IndexResult(
            int total,
            int added,
            long existingBefore,
            boolean skipped,
            String message) {
    }
}
