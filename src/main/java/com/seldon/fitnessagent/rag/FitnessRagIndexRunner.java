package com.seldon.fitnessagent.rag;

import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 应用启动完成后自动触发 RAG 灌库，保证知识库非空、对话与 Agent 检索链路可用。
 *
 * <p>仅当 rag.enable=true 时生效（与 {@link FitnessRagIndexService} 保持同样的条件）。
 * <p>{@link FitnessRagIndexService#index(boolean)} 内部已做 CAS 防并发 + 已灌库跳过，
 * 因此这里传 force=false 是幂等的：首次启动灌入，之后重启直接跳过。
 *
 * @author lyx-anning
 */
@Slf4j
@Component
@ConditionalOnProperty(name = "rag.enable", havingValue = "true")
public class FitnessRagIndexRunner {

    private final FitnessRagIndexService fitnessRagIndexService;

    /**
     * 是否启动自动灌库，默认开启；置为 false 可回退为仅通过 /rag/reindex 手动触发。
     */
    @Value("${rag.auto-index-on-startup:true}")
    private boolean autoIndexOnStartup;

    public FitnessRagIndexRunner(FitnessRagIndexService fitnessRagIndexService) {
        this.fitnessRagIndexService = fitnessRagIndexService;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void indexOnStartup() {
        if (!autoIndexOnStartup) {
            log.info("rag.auto-index-on-startup=false，跳过启动自动灌库");
            return;
        }
        // 灌库涉及批量 Embedding 调用与限流退避，属于长 IO，放虚拟线程异步执行，避免阻塞应用启动
        Thread.ofVirtual()
                .name("rag-auto-index")
                .start(() -> {
                    try {
                        FitnessRagIndexService.IndexResult result = fitnessRagIndexService.index(false);
                        log.info("启动自动灌库结束: total={}, added={}, existingBefore={}, skipped={}, message={}",
                                result.total(), result.added(), result.existingBefore(),
                                result.skipped(), result.message());
                    }
                    catch (Exception e) {
                        log.error("启动自动灌库失败，可稍后通过 POST /rag/reindex 手动触发: {}", e.getMessage(), e);
                    }
                });
    }
}
