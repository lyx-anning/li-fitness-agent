-- =============================================================
-- 用户与健身数据基础表结构（PostgreSQL）—— 从 0 初始化脚本
-- 约定：
--   * 列名 snake_case，配合 mybatis map-underscore-to-camel-case
--   * 逻辑删除：is_deleted，查询一律过滤 is_deleted = FALSE
--   * 软删除下的唯一性用「部分唯一索引」(WHERE is_deleted = FALSE)，
--     避免软删记录长期占用唯一位
--   * 审计字段：created_at / created_by / updated_at / updated_by
--     updated_at 由应用层 SQL 显式置为 CURRENT_TIMESTAMP（与 chat 表一致）
--   * 所有字段直接写在 CREATE TABLE 内，无增量 ALTER，适用于全新库
-- 幂等：所有对象使用 IF NOT EXISTS
-- =============================================================

-- 1. 用户账号表：登录鉴权（账号密码 + 微信 OAuth）
CREATE TABLE IF NOT EXISTS user_account (
    id              BIGSERIAL   PRIMARY KEY,
    username        VARCHAR(64),                 -- 账号名，纯微信登录时可空
    password_hash   VARCHAR(100),                -- BCrypt 哈希，纯微信登录时可空
    wechat_openid   VARCHAR(64),                 -- 微信 openid
    wechat_unionid  VARCHAR(64),                 -- 微信 unionid（多应用场景）
    role            VARCHAR(20) NOT NULL DEFAULT 'USER',  -- USER / ADMIN
    is_deleted      BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by      BIGINT,
    updated_at      TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      BIGINT
);

-- 未删除记录内，username / wechat_openid 各自唯一（空值不参与）
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_account_username_active
    ON user_account (username)
    WHERE is_deleted = FALSE AND username IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_user_account_openid_active
    ON user_account (wechat_openid)
    WHERE is_deleted = FALSE AND wechat_openid IS NOT NULL;

-- 2. 用户基础信息表：身体档案，与 user_account 1:1
CREATE TABLE IF NOT EXISTS user_profile (
    id                   BIGSERIAL    PRIMARY KEY,
    user_id              BIGINT       NOT NULL,  -- 关联 user_account.id
    gender               SMALLINT,               -- 0未知 / 1男 / 2女
    birthday             DATE,
    height_cm            NUMERIC(5,2),
    initial_weight_kg    NUMERIC(5,2),           -- 初始体重
    current_weight_kg    NUMERIC(5,2),           -- 当前体重（冗余缓存）
    target_weight_kg     NUMERIC(5,2),           -- 目标体重
    fitness_goal         VARCHAR(20),            -- 增肌 / 减脂 / 塑形（与 RAG goal 对齐）
    training_experience  VARCHAR(20),            -- 新手 / 中级 / 高级
    weekly_training_days SMALLINT,               -- 每周可训练频次
    has_injury           BOOLEAN      NOT NULL DEFAULT FALSE,  -- 是否有伤病
    injury_desc          TEXT,                   -- 伤病部位/描述
    dietary_restrictions VARCHAR(255),           -- 饮食禁忌/偏好
    is_deleted           BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by           BIGINT,
    updated_at           TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by           BIGINT,
    CONSTRAINT fk_user_profile_account FOREIGN KEY (user_id)
        REFERENCES user_account (id) ON DELETE CASCADE
);

-- 每个用户仅一条有效档案
CREATE UNIQUE INDEX IF NOT EXISTS uk_user_profile_user_active
    ON user_profile (user_id)
    WHERE is_deleted = FALSE;

-- 3. 用户每日健康数据记录表：与 user_account 1:N
CREATE TABLE IF NOT EXISTS user_daily_health_record (
    id                 BIGSERIAL    PRIMARY KEY,
    user_id            BIGINT       NOT NULL,    -- 关联 user_account.id
    record_date        DATE         NOT NULL,    -- 记录日期
    weight_kg          NUMERIC(5,2),             -- 当日体重
    body_fat_percent   NUMERIC(4,1),             -- 体脂率（%）
    resting_hr         INTEGER,                  -- 静息心率（次/分）
    training_minutes   INTEGER,                  -- 当日训练时长（分钟，手动记录）
    exercise_calories  INTEGER,                  -- 当日运动消耗
    intake_calories    INTEGER,                  -- 当日摄入热量
    protein_g          NUMERIC(6,2),             -- 蛋白质
    carbs_g            NUMERIC(6,2),             -- 碳水
    fat_g              NUMERIC(6,2),             -- 脂肪
    water_ml           INTEGER,                  -- 饮水量
    sleep_hours        NUMERIC(4,1),             -- 睡眠时长
    steps              INTEGER,                  -- 步数
    training_done      BOOLEAN      NOT NULL DEFAULT FALSE,  -- 已废弃手填：趋势接口的“是否训练”由 plan_execution 派生，健康打卡不再写入
    note               TEXT,
    is_deleted         BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at         TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by         BIGINT,
    updated_at         TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by         BIGINT,
    CONSTRAINT fk_daily_record_account FOREIGN KEY (user_id)
        REFERENCES user_account (id) ON DELETE CASCADE
);

-- 每人每天仅一条有效记录（软删后可重新录入同日）
CREATE UNIQUE INDEX IF NOT EXISTS uk_daily_record_user_date_active
    ON user_daily_health_record (user_id, record_date)
    WHERE is_deleted = FALSE;

-- 按用户查询趋势
CREATE INDEX IF NOT EXISTS idx_daily_record_user_date
    ON user_daily_health_record (user_id, record_date DESC);

-- 4. 对话表 chat_conversation：每对话一行，兼具记忆摘要态与对话回显元数据
--    id 为后端生成的纯 conversationId（UUID），不拼 userId；归属靠 user_id 列过滤
CREATE TABLE IF NOT EXISTS chat_conversation (
    id                 VARCHAR(64)  PRIMARY KEY,       -- 后端生成的 conversationId（UUID）
    user_id            BIGINT,                         -- 归属用户（可空兼容旧数据/匿名）
    title              VARCHAR(120),                   -- 首条用户消息截断，列表展示
    summary            TEXT,                           -- 较早历史的增量摘要
    summary_until_seq  BIGINT      NOT NULL DEFAULT 0, -- 摘要已推进到的消息 seq
    summary_updated_at TIMESTAMP,
    created_at         TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at         TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 对话列表：按用户 + 活跃时间倒序
CREATE INDEX IF NOT EXISTS idx_chat_conversation_user
    ON chat_conversation (user_id, updated_at DESC);

-- 5. 消息表 chat_message：追加写入，不因窗口裁剪而删除
CREATE TABLE IF NOT EXISTS chat_message (
    seq             BIGSERIAL    PRIMARY KEY,
    conversation_id VARCHAR(64)  NOT NULL,   -- 关联 chat_conversation.id
    role            VARCHAR(16)  NOT NULL,   -- USER / ASSISTANT / SYSTEM / TOOL
    content         TEXT,
    token_count     INTEGER,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_chat_message_conversation
    ON chat_message (conversation_id, seq);

-- 6. Token 用量计数表 user_token_usage：按用户+日期+模型累计 LLM token，用于每日配额限流与成本分账
--    纯计数/指标表，不做软删（与 chat_message 一致）；跨天靠 usage_date 自然重置
--    注意：本文件只对新库生效。CREATE TABLE IF NOT EXISTS 不逐列 diff 已存在的表，
--    改过这里的表定义后，老库需另写幂等 ALTER（ADD COLUMN IF NOT EXISTS）手动补齐
CREATE TABLE IF NOT EXISTS user_token_usage (
    id            BIGSERIAL   PRIMARY KEY,
    user_id       BIGINT      NOT NULL,          -- 关联 user_account.id
    usage_date    DATE        NOT NULL,          -- 用量所属日期
    model         VARCHAR(64) NOT NULL DEFAULT 'unknown', -- 本次调用命中的模型名；'unknown' 只给历史回填行
    tokens_used   BIGINT      NOT NULL DEFAULT 0, -- 当日该模型累计 token（prompt+completion），配额判定看这个
    input_tokens  BIGINT,                       -- 输入累计；NULL=该行未分粒度统计（历史行），不是 0
    output_tokens BIGINT,                       -- 输出累计；同上。阶梯价与成本换算靠这两列
    request_count INTEGER     NOT NULL DEFAULT 0, -- 当日该模型请求次数
    created_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at    TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP
);

-- 一天一个模型一行；查当日总用量必须 SUM 不能 MAX（见 UserTokenUsageMapper）
CREATE UNIQUE INDEX IF NOT EXISTS uk_token_usage_user_date_model
    ON user_token_usage (user_id, usage_date, model);

-- =============================================================
-- 7. 动作库 exercise：训练计划/打卡引用的标准动作字典
--    scope=GLOBAL 为公共库（user_id 空）；scope=USER 为用户沉淀的自定义动作（待审 status=PENDING）
--    枚举码对应 com.seldon.fitnessagent.model.enums 下 MuscleGroup/ExerciseCategory/Equipment/Difficulty
CREATE TABLE IF NOT EXISTS exercise (
    id                BIGSERIAL    PRIMARY KEY,
    name              VARCHAR(80)  NOT NULL,        -- 标准中文名
    name_en           VARCHAR(120),                 -- 英文名
    aliases           VARCHAR(240),                 -- 别名，逗号分隔（模糊匹配用）
    category          VARCHAR(16)  NOT NULL,        -- STRENGTH / CARDIO / FLEXIBLE
    primary_muscle    VARCHAR(16)  NOT NULL,        -- 主动肌群 MuscleGroup 码
    secondary_muscles VARCHAR(120),                 -- 协同肌群，逗号分隔
    equipment         VARCHAR(24)  NOT NULL,        -- 器材 Equipment 码
    difficulty        VARCHAR(16)  NOT NULL DEFAULT 'BEGINNER', -- BEGINNER/INTERMEDIATE/ADVANCED
    contraindications VARCHAR(240),                 -- 禁忌标签，逗号分隔：KNEE/LOWER_BACK/SHOULDER/WRIST/HYPERTENSION
    image_url         VARCHAR(512),                 -- 示意图（可选，后续导开源数据）
    scope             VARCHAR(12)  NOT NULL DEFAULT 'GLOBAL',   -- GLOBAL / USER
    user_id           BIGINT,                       -- scope=USER 时的归属用户
    status            VARCHAR(12)  NOT NULL DEFAULT 'ACTIVE',   -- ACTIVE / PENDING
    is_deleted        BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by        BIGINT,
    updated_at        TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by        BIGINT
);

-- 公共库内同名唯一（软删后可重建）
CREATE UNIQUE INDEX IF NOT EXISTS uk_exercise_global_name
    ON exercise (name) WHERE is_deleted = FALSE AND scope = 'GLOBAL';

-- 候选集查询：按类别/肌群/器材过滤
CREATE INDEX IF NOT EXISTS idx_exercise_filter
    ON exercise (category, primary_muscle, equipment) WHERE is_deleted = FALSE;

-- =============================================================
-- 8. 训练计划 training_plan + 明细 training_plan_item（M1）
--    周模板循环制：day_index 1-7 周内天，weeks 为重复周数；休息日存 rest=TRUE 单行
CREATE TABLE IF NOT EXISTS training_plan (
    id              BIGSERIAL    PRIMARY KEY,
    user_id         BIGINT       NOT NULL,          -- 关联 user_account.id
    title           VARCHAR(120) NOT NULL,
    goal            VARCHAR(16),                    -- CUT / BULK / RECOMP（对齐 RAG goal 码）
    weeks           INTEGER      NOT NULL DEFAULT 1,
    days_per_week   INTEGER      NOT NULL,
    equipment       VARCHAR(160),                   -- 生成时限定的器材码，逗号分隔
    summary         TEXT,                           -- 总体说明/进阶提示
    source          VARCHAR(12)  NOT NULL DEFAULT 'GENERATED', -- GENERATED / CHAT
    conversation_id VARCHAR(64),                    -- 对话内保存时溯源
    status          VARCHAR(12)  NOT NULL DEFAULT 'ACTIVE',    -- ACTIVE / PAUSED / DONE
    is_deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by      BIGINT,
    updated_at      TIMESTAMP    NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by      BIGINT
);

CREATE INDEX IF NOT EXISTS idx_training_plan_user
    ON training_plan (user_id, updated_at DESC);

CREATE TABLE IF NOT EXISTS training_plan_item (
    id           BIGSERIAL   PRIMARY KEY,
    plan_id      BIGINT      NOT NULL,              -- 关联 training_plan.id
    day_index    INTEGER     NOT NULL,              -- 周内第几天 1-7
    rest         BOOLEAN     NOT NULL DEFAULT FALSE,
    focus        VARCHAR(60),                       -- 当日主题：如 推/拉/腿
    exercise_id  BIGINT,                            -- 引用 exercise.id（休息日/纯文本动作可空）
    action_name  VARCHAR(80),                       -- 冗余展示名（取自动作库，防改名影响历史）
    category     VARCHAR(16),                       -- 冗余：STRENGTH/CARDIO/FLEXIBLE
    sets         INTEGER,                           -- 组数
    reps         VARCHAR(24),                       -- 次数，支持 "8-12"/"力竭"
    weight_kg    NUMERIC(6,1),                      -- 建议重量，自重类可空
    duration_min INTEGER,                           -- 有氧时长（分钟）
    notes        VARCHAR(240),
    sort         INTEGER     NOT NULL DEFAULT 0,    -- 当日内顺序
    is_deleted   BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by   BIGINT,
    updated_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by   BIGINT
);

CREATE INDEX IF NOT EXISTS idx_plan_item_plan
    ON training_plan_item (plan_id, day_index, sort);

-- =============================================================
-- 9. 计划打卡 plan_execution（M2）
--    组级粒度：一个动作一天 N 组即 N 行；重打卡按 (plan_item_id, exec_date) 整组替换；
--    day_index 冗余自 training_plan_item，回看免 join
CREATE TABLE IF NOT EXISTS plan_execution (
    id           BIGSERIAL   PRIMARY KEY,
    plan_id      BIGINT      NOT NULL,              -- 关联 training_plan.id
    user_id      BIGINT      NOT NULL,              -- 冗余，越权/统计便捷
    exec_date    DATE        NOT NULL,              -- 打卡日期（可补卡，不可未来）
    day_index    INTEGER     NOT NULL,              -- 周内第几天（服务端由 plan_item 派生）
    plan_item_id BIGINT      NOT NULL,              -- 关联 training_plan_item.id
    exercise_id  BIGINT,                            -- 冗余自 plan_item
    action_name  VARCHAR(80),                       -- 冗余展示名
    category     VARCHAR(16),                       -- 冗余：STRENGTH/CARDIO/FLEXIBLE
    set_no       INTEGER     NOT NULL,              -- 第几组，1 起
    completed    BOOLEAN     NOT NULL DEFAULT TRUE, -- 该组是否完成
    reps         INTEGER,                           -- 实际完成次数（数值，区别于计划的 "8-12"）
    weight_kg    NUMERIC(6,1),                      -- 实际重量，自重类可空
    duration_min INTEGER,                           -- 有氧/计时组时长（分钟）
    notes        VARCHAR(240),
    is_deleted   BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by   BIGINT,
    updated_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by   BIGINT
);

CREATE INDEX IF NOT EXISTS idx_plan_exec_plan_date
    ON plan_execution (plan_id, exec_date, plan_item_id, set_no) WHERE is_deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_plan_exec_user_date
    ON plan_execution (user_id, exec_date DESC) WHERE is_deleted = FALSE;

-- =============================================================
-- 10. 当日计划调整 plan_day_adjustment（方案A：状态差/生病临时降级，不动周模板）
--     日期→模板日映射约定：day_index = ((date - 计划创建日) mod 7) + 1，服务端派生
-- =============================================================

CREATE TABLE IF NOT EXISTS plan_day_adjustment (
    id           BIGSERIAL   PRIMARY KEY,
    plan_id      BIGINT      NOT NULL,
    user_id      BIGINT      NOT NULL,
    adjust_date  DATE        NOT NULL,
    day_index    INTEGER     NOT NULL,
    mode         VARCHAR(8)  NOT NULL,
    reason       VARCHAR(120),
    items_json   TEXT,
    is_deleted   BOOLEAN     NOT NULL DEFAULT FALSE,
    created_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    created_by   BIGINT,
    updated_at   TIMESTAMP   NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_by   BIGINT
);

-- 同日重调：服务层先软删再插入，部分唯一索引保证活跃行每日一条
CREATE UNIQUE INDEX IF NOT EXISTS uk_adjust_plan_date
    ON plan_day_adjustment (plan_id, adjust_date) WHERE is_deleted = FALSE;

CREATE INDEX IF NOT EXISTS idx_adjust_user_date
    ON plan_day_adjustment (user_id, adjust_date DESC) WHERE is_deleted = FALSE;

-- =============================================================
-- 初始化管理员：先通过 /api/auth/register 注册，再手动提升角色
-- UPDATE user_account SET role = 'ADMIN' WHERE username = '你的管理员账号' AND is_deleted = FALSE;
-- =============================================================
