-- 公司资料树 (任务计划 2026-12-16 S1): 独立新资料区, 目录树 + 目录文件两表, 与 kb_file 扁平页零耦合
-- kb_dir = exp_node 形状 (V18 先例): 无 deleted 列, 空子树连带物理删 (用户拍板); 审计四列
CREATE TABLE kb_dir (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    parent_id  BIGINT,                   -- 父目录 id (NULL = 根)
    name       VARCHAR(100) NOT NULL,    -- 目录名 (同层唯一)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
-- 同层重名唯一: NULL 根 COALESCE 折 0 (PG NULLS DISTINCT 陷阱, uk_exp_node_sibling 同款)
CREATE UNIQUE INDEX uk_kb_dir_sibling ON kb_dir (COALESCE(parent_id, 0), name);

-- 目录文件: 一文件一行 (name = 原文件名), path = FileStore 落盘相对路径 (biz=kbfile 通道复用)
CREATE TABLE kb_dir_file (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    dir_id     BIGINT        NOT NULL,   -- 所属目录 (kb_dir.id)
    name       VARCHAR(255)  NOT NULL,   -- 原文件名
    path       VARCHAR(500)  NOT NULL,   -- 落盘相对路径 kbfile/<yyyyMM>/<hex>_<name>
    size       BIGINT,                   -- 字节数
    type       VARCHAR(100),             -- MIME
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_kb_dir_file_dir ON kb_dir_file (dir_id);