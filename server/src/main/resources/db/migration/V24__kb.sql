-- V24: 企业知识库 (t2.9, 对齐 app kb.js v30; 核心是版本)
--   kb_doc   一行 = 一个版本 (kbId 组键; 已发布内容不可改; 生效由日期算出不存「生效中」)
--   kb_read  阅读回执 (append-only; 绑版本号: 读过 v1 ≠ 读过 v2)
--   kb_case  判例问答 (append-only; 挂某一版, 升版后 stale 需人确认)
--   菜单 290~292 (finance:kb 全员除供应商; kbEdit/kbAnswer=财务与管理层)
--   见 docs/specs/kb.md

CREATE TABLE kb_doc (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kb_id        VARCHAR(32)   NOT NULL, -- 同一条知识的组键 KB0001
    version      INT           NOT NULL,
    state        SMALLINT      NOT NULL DEFAULT 0, -- 0 草稿 1 已发布 2 已作废
    title        VARCHAR(200)  NOT NULL,
    cat          VARCHAR(32)   NOT NULL, -- 标注规范/质检标准/工具操作/客户特殊要求/交付与验收/安全与保密/其他
    project_id   BIGINT,               -- 绑项目 → 读者=项目组; 空=全员
    project_name VARCHAR(200),
    customer_id  BIGINT,
    tags         JSONB         NOT NULL DEFAULT '[]',
    body         TEXT          NOT NULL,
    effect_on    DATE,                -- 生效日 (可未来; 生效与否由日期算)
    must_read    BOOLEAN       NOT NULL DEFAULT FALSE,
    change_log   VARCHAR(500),
    by_name      VARCHAR(100),        -- 维护人快照
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_kb_doc UNIQUE (kb_id, version)
);
CREATE INDEX idx_kb_doc_kb ON kb_doc (kb_id, version DESC);
COMMENT ON TABLE kb_doc IS '知识条目 v30: 一行=一个版本; 「这批数据按哪一版标的」拿日期就能查';

CREATE TABLE kb_read (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kb_id       VARCHAR(32)   NOT NULL,
    doc_id      BIGINT        NOT NULL, -- 绑版本
    version     INT           NOT NULL,
    reader_name VARCHAR(100)  NOT NULL,
    read_on     DATE,
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_kb_read UNIQUE (doc_id, reader_name)
);
COMMENT ON TABLE kb_read IS '阅读回执 (append-only): 读过 v1 不等于读过 v2';

CREATE TABLE kb_case (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    doc_id        BIGINT        NOT NULL, -- 挂某一版
    kb_id         VARCHAR(32)   NOT NULL,
    title         VARCHAR(200)  NOT NULL,
    question      TEXT          NOT NULL,
    answer        TEXT,
    verdict       SMALLINT,             -- 1 判为合格 2 判为不合格 3 按情况分流 4 待定
    state         SMALLINT      NOT NULL DEFAULT 0, -- 0 待回答 1 已定论
    stale         BOOLEAN       NOT NULL DEFAULT FALSE, -- 升版后待确认是否仍适用
    asker_name    VARCHAR(100)  NOT NULL,
    answerer_name VARCHAR(100),
    answered_at   TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_kb_case ON kb_case (doc_id, id DESC);
COMMENT ON TABLE kb_case IS '判例问答 (v30): 挂某一版; 升版后 stale=true 需人确认是否仍适用';

-- ---------------------------------------------------------------------
-- 菜单/权限: 知识库全员除供应商可读可问; 编辑/回答=财务与管理层
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (290, 0,   '知识库',   1, '/kb', 'kb/index', 'finance:kb',       48, 0, 0),
    (291, 290, '条目编辑', 2, NULL, NULL, 'finance:kbEdit',   10, 0, 0),
    (292, 290, '判例回答', 2, NULL, NULL, 'finance:kbAnswer', 20, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 290), (1, 291), (1, 292),
    (5, 290), (5, 291), (5, 292),
    (7, 290), (7, 292),
    (8, 290), (8, 292),
    (2, 290), (3, 290), (6, 290), (9, 290);
