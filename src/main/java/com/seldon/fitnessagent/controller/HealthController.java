package com.seldon.fitnessagent.controller;

import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * @author lyx-anning
 * @title: HeatrhController
 * @date 2026/4/1621:58
 */
@Tag(name = "健康检查", description = "服务存活探针")
@RestController
@RequestMapping("/health")
public class HealthController {

    @Operation(summary = "健康检查", description = "返回 ok 表示服务存活")
    @GetMapping
    public String healthCheck() {
        return "ok";
    }
}
