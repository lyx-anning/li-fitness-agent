-- 首次初始化时自动执行（仅数据目录为空时触发）
-- vector：PGVector 向量检索扩展，Spring AI 建 vector_store 表的前置依赖
CREATE EXTENSION IF NOT EXISTS vector;
-- hstore / uuid-ossp：Spring AI PgVectorStore 初始化 schema 时使用
CREATE EXTENSION IF NOT EXISTS hstore;
CREATE EXTENSION IF NOT EXISTS "uuid-ossp";