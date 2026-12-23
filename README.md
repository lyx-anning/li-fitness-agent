# Li Fitness Agent

基于 Spring AI 的对话式健身 AI Agent：RAG 知识问答、ReAct 自主规划智能体、AI 训练计划生成与执行闭环（打卡 / 进度回看 / 当日降级调整）。

后端 Spring Boot 3.5 + PostgreSQL 16（pgvector），前端 Vue 3 + TypeScript，已在阿里云 2C2G 单台 ECS 上生产部署——**不引入 Redis / 网关等额外中间件**，限流、配额、记忆、向量检索全部单机闭环。

---

## ✨ 核心亮点

### 1. 从架构上杜绝"动作名幻觉"的训练计划生成

LLM 生成训练计划最容易编造不存在的动作。本项目的做法是**受控候选集**：提示词只给出动作库中真实存在的 `exerciseId` 列表，模型输出仅允许引用 ID，动作名称 / 类别 / 肌群由服务端从数据库回填；再经硬校验（ID 必须在候选集内、训练日结构合法），违规时携带具体错误让模型重试。档案不完整时通过 `GET /plan/preflight` 引导前端弹窗建档，伤病字段自动映射为动作禁忌。
→ `service/TrainingPlanService.java`

### 2. 无 Redis 的分层限流与 LLM 成本控制

2C2G 单机、不引中间件的约束下分两层：**接口层**用 Bucket4j 进程内令牌桶（登录用户按 userId、匿名按 IP 分桶，惰性结算零闲置成本）；**成本层**用 PostgreSQL 计数表做每用户每日 Token 配额，通过 Spring AI Advisor 在模型调用前检查、响应后从 `metadata.usage` 记账，超限返回 429。配额持久化跨重启有效，与限流桶各司其职。
→ `ratelimit/`、`advisor/TokenUsageAdvisor.java`、`service/TokenQuotaService.java`

### 3. SSE 流式输出的工程细节

智能体回答经 SSE 流式回传，处理了三个真实坑：多行内容按 SSE 规范拆成多个 `data:` 帧（否则换行导致 Emitter 提前关闭）；会话 ID 通过首包 `event:meta` 回传（EventSource 读不到自定义响应头）；ToolCallAgent 加循环保险防止模型无限规划。

### 4. 零 API Key 跑通全部 AI 功能的 Mock 测试体系

自研 `MockChatModel` 支持脚本化输出（`answer` / `plan-chart` / `plan-json` / `markdown-broken`），其中 `plan-json` 能**动态解析提示词中的候选集**返回合法的 structured JSON——不配任何模型密钥即可离线验证"候选集 → 结构化生成 → 硬校验 → 落库"完整链路，也让 AI 功能的单元测试可重复、零成本。
→ `mock/MockChatModel.java`、`src/main/resources/application-mock.yml`

## 🏗 架构

![Li Fitness Agent 架构图](docs/images/architecture.png)

> 架构图由 draw.io 绘制后导出，仓库只带导出图，不带可编辑源文件。

```
请求链路速览：
/api/ai/** → AuthInterceptor(JWT) → RateLimit(令牌桶) → FitCoach/FitManus
           → DashScope(+PgVector RAG 检索注入) → SSE 流式回传
```

## 🖥 功能总览

<!-- 截图素材待补：docs/images/ 下放 计划详情页、对话页、进度曲线 各一张 -->

| 模块 | 说明 |
|---|---|
| 智能体对话 | ReAct 自主规划 + 9 个工具（知识检索 / 联网搜索 / PDF 生成 / 档案落库…），SSE 流式输出 |
| RAG 知识问答 | 健身知识 Markdown 分块入库，PgVector 向量检索，按训练目标过滤注入上下文 |
| 训练计划 | AI 生成（受控候选集 + 硬校验）· 每日打卡 · 进度曲线 · 当日 LIGHTEN/REST 降级调整 |
| 用户体系 | 注册登录（BCrypt + JWT）· 微信 OAuth · 首次对话引导建档 · 每日健康记录 |
| 安全与成本 | 拦截器鉴权链（用户/管理员双层）· QPS 限流 · 每日 Token 配额 · 动作库管理端 |

## 🚀 快速开始

### 环境要求

JDK 21 · Maven Wrapper（仓库自带）· PostgreSQL 16 + pgvector 扩展 · （可选）DashScope API Key

### 配置

```bash
cp src/main/resources/application-local.yml.example src/main/resources/application-local.yml
# 按需填其中的数据库 / DashScope / SMTP 等项；该文件已被 .gitignore 排除，密钥不会进版本库
```

> `src/main/resources/document/` 只为复现 RAG 灌库流程提供了一份 `sample-fat-loss.md`，完整知识库文档属作者自有内容不分发。换成自己的 Markdown 即可，`rag.document-location` 默认按 `classpath:document/*.md` 全量扫描，保留 front matter 的 `goal` / `goal_label` 字段就能被检索增强按训练目标过滤。不打算配任何密钥，直接跳过下面的真实模型模式，用 Mock 模式跑全部功能。

### 初始化数据库

```bash
psql -U postgres -c "CREATE DATABASE li_fitness_agent"
psql -U postgres -d li_fitness_agent -f deploy/db/schema.sql      # 11 张业务表
psql -U postgres -d li_fitness_agent -f deploy/db/seed-exercise.sql  # 54 个动作种子
```

### 真实模型模式

```bash
# 配置 spring.ai.dashscope.api-key（环境变量或 application.yml）后：
./mvnw spring-boot:run -Dspring-boot.run.profiles=local
# 服务起于 http://localhost:8123/api，接口文档 http://localhost:8123/api/doc.html
```

### 零密钥体验模式（Mock 大模型）

不需要任何 API Key，全部 AI 功能可体验：

```bash
# 普通对话 + 计划卡片渲染
./mvnw spring-boot:run -Dspring-boot.run.profiles=local,mock

# 离线跑通训练计划生成全链路（候选集→结构化输出→校验→落库）
LLM_MOCK_SCRIPT=plan-json ./mvnw spring-boot:run -Dspring-boot.run.profiles=local,mock
```

`local` profile 关闭 JWT 并注入默认用户，`mock` profile 以脚本化 MockChatModel 顶替真实模型（脚本种类见 `mock/` 包内注释与 `application-mock.yml`）。

### Docker 部署

Mac（arm64）上 `docker buildx --platform linux/amd64 --push` 交叉构建 → 推镜像仓库 → 服务器 `docker compose up -d`，Nginx + 后端双容器、主机原生 PostgreSQL。可直接改用的文件都在仓库里：`deploy/docker-compose.yml`、`deploy/nginx/nginx.conf`、`deploy/.env.example`（复制成 `deploy/.env` 后填值，`.env` 不入库）。

上线前至少确认这五项：`AUTH_REGISTER_ENABLED=false`、`JWT_SECRET` 换成强随机值（**别用 `application.yml` 里那个开发默认值**）、`CORS_ALLOWED_ORIGINS` 指向真实域名、安全组只放 80/22、生产关闭接口文档（`application-prod.yml` 已默认关）。

## 📁 项目结构

```
src/main/java/com/seldon/fitnessagent/
├── agent/        # ReAct / ToolCallAgent / FitManus 自主规划智能体（循环保险）
├── app/          # FitCoach 对话应用（RAG Advisor 装配）
├── rag/          # Markdown 分块加载、PgVector 向量库、索引任务、检索增强
├── memory/       # PG 持久化 ChatMemory + 滚动摘要服务
├── service/      # 计划生成/打卡/当日调整、动作库、用户、Token 配额、JWT
├── tool/         # Agent 工具集（知识检索/联网/PDF/邮件/档案/终止…）
├── advisor/      # TokenUsageAdvisor（配额检查与用量记账切面）
├── mock/         # MockChatModel：脚本化离线大模型
├── controller/   # REST/SSE 接口层（含 admin 管理端）
└── config/       # 拦截器链 / CORS / MyBatis / knife4j 装配
deploy/           # docker-compose.yml、nginx/、db/（schema.sql + 动作种子）
docs/images/      # 仅公开 README 引用的那张架构图 PNG
src/main/resources/document/   # RAG 知识库 Markdown（仓库仅带一份 sample）
```

## 📚 设计说明在哪

深入的设计与验证文档（限流算法选型对比、RAG 调参记录、上线安全检查清单、踩坑日志）含线上环境细节，**未随仓库分发**。想快速定位设计结论，仓库内这些位置可直接读：

- 限流与 Token 配额：`ratelimit/`、`advisor/TokenUsageAdvisor.java`、`service/TokenQuotaService.java`
- 零密钥测试体系：`mock/` 包、`src/main/resources/application-mock.yml`
- RAG 分块与元数据富化：`rag/MarkdownChunkLoader.java`、`rag/MyDocumentEnricher.java`
- 部署拓扑：`deploy/docker-compose.yml`、`deploy/nginx/nginx.conf`、`deploy/.env.example`
- 数据库结构：`deploy/db/schema.sql`（11 张表）、`deploy/db/seed-exercise.sql`（54 个动作种子）

## ⚙️ 技术栈

Spring Boot 3.5.13 · Java 21 · Spring AI 1.0.0 + spring-ai-alibaba 1.0.0.2（DashScope qwen / embedding）· PostgreSQL 16 + pgvector · MyBatis 3.0.5 · JJWT 0.12.6 · Bucket4j 8.10.1 · iText 9.1.0 · knife4j 4.5.0 · Docker + Nginx ｜ 前端独立仓库：Vue 3 + TypeScript + Element Plus

## 🗺 Roadmap

- 聊天驱动的计划调整/生成（Agent 工具接入训练计划域）
- 登录风控：多次失败渐进式图形验证码 + 注册验证码
- HTTPS 证书接入与微信小程序端
- 多模态能力（食物图片识别热量估算）

## 📄 License

[MIT](LICENSE) —— 可自由使用、修改、再分发，保留版权声明即可。

两点边界说明：

- `src/main/resources/document/` 的完整健身知识库文档是作者整理的自有内容，**不在 MIT 授权范围内、不随仓库分发**，仓库只带 `sample-fat-loss.md` 用于复现流程。
- 本项目的营养与训练建议属一般性教育信息，不构成医疗诊断或处方；部署前请替换所有 `${ENV}` 占位与开发默认密钥。
