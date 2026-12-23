package com.seldon.fitnessagent.controller.admin;

import com.seldon.fitnessagent.rag.FitnessRagIndexService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.util.StringUtils;
import org.springframework.web.bind.annotation.*;

import java.util.Map;

/**
 * @author lyx-anning
 * @title: FitnessRagAdminController
 * @date 2026/09/1522:08
 */

@Tag(name = "RAG 管理端", description = "知识库重建索引（仅 rag.enable=true 时启用，需 X-Admin-Token）")
@RestController
@RequestMapping("/rag")
@ConditionalOnProperty(name = "rag.enable", havingValue = "true")
public class FitnessRagAdminController {

    private final FitnessRagIndexService fitnessRagIndexService;

    @Value("${rag.admin-token:}")
    private String adminToken;

    public FitnessRagAdminController(FitnessRagIndexService fitnessRagIndexService) {
        this.fitnessRagIndexService = fitnessRagIndexService;
    }

    @Operation(summary = "重建索引", description = "重新灌入知识库文档；force=true 强制全量重建")
    @PostMapping("/reindex")
    public ResponseEntity<?> reindex(
            @Parameter(description = "管理端令牌，需与服务配置一致")
            @RequestHeader(value = "X-Admin-Token", required = false) String token,
            @Parameter(description = "是否强制全量重建")
            @RequestParam(defaultValue = "false") boolean force) {

        if (!StringUtils.hasText(adminToken) || !adminToken.equals(token)) {
            return ResponseEntity.status(HttpStatus.FORBIDDEN)
                    .body(Map.of("error", "invalid rag admin token"));
        }

        return ResponseEntity.ok(fitnessRagIndexService.index(force));
    }
}
