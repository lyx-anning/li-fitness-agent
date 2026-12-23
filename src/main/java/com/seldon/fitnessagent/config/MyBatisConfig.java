package com.seldon.fitnessagent.config;

import org.mybatis.spring.annotation.MapperScan;
import org.springframework.context.annotation.Configuration;

/**
 * MyBatis Mapper 统一扫描配置。
 *
 * <p>所有 Mapper 已上提到顶层 {@code com.seldon.fitnessagent.mapper} 包，
 * 这里集中扫描，替代原先分散在 memory / user 模块的多个 @MapperScan。
 *
 * @author lyx-anning
 */
@Configuration
@MapperScan("com.seldon.fitnessagent.mapper")
public class MyBatisConfig {
}
