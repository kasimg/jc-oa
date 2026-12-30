-- =====================================================================
-- V354__biz_trail_record.sql — 统一业务留痕与时间线 (ticket 02)
--   四类记录共表存储, 历史只追加 (AppendOnlyEntity: 无 updated_*/deleted; 写侧只 insert):
--     SOURCE_DOC       原始凭证及识别结果 (payload: attachments/ocrRaw/confirmed/diff)
--     FIELD_CHANGE     字段变更 (payload: changes[{field,label,before,after,sensitivity}])
--     STATUS_CHANGE    状态流转 (payload: fromStatus/toStatus)
--     CONFIRM_SNAPSHOT 对账确认快照 (payload: snapshot{...})
--   单据及版本、项目/供应商快照、业务发生日期 occurred_on 与操作时间 created_at 分开保存;
--   project_codes 支撑多项目单据被项目数据范围并集裁行; visibility=SUPPLIER 供供应商会话自见。
-- =====================================================================

CREATE TABLE biz_trail_record (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind           VARCHAR(32)  NOT NULL,
    doc_type       VARCHAR(64)  NOT NULL,
    doc_id         BIGINT,
    doc_code       VARCHAR(128) NOT NULL DEFAULT '',
    doc_version    INTEGER,
    project_code   VARCHAR(128) NOT NULL DEFAULT '',
    project_name   VARCHAR(256) NOT NULL DEFAULT '',
    project_codes  JSONB        NOT NULL DEFAULT '[]'::jsonb,
    supplier_code  VARCHAR(64)  NOT NULL DEFAULT '',
    supplier_name  VARCHAR(256) NOT NULL DEFAULT '',
    visibility     VARCHAR(16)  NOT NULL DEFAULT 'INTERNAL',
    occurred_on    DATE,
    action         VARCHAR(64)  NOT NULL DEFAULT '',
    source         VARCHAR(16)  NOT NULL,
    actor_id       BIGINT,
    actor_name     VARCHAR(128) NOT NULL DEFAULT '',
    reason         TEXT         NOT NULL DEFAULT '',
    payload        JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_by     BIGINT,
    created_at     TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT ck_biz_trail_kind CHECK (kind IN
        ('SOURCE_DOC', 'FIELD_CHANGE', 'STATUS_CHANGE', 'CONFIRM_SNAPSHOT')),
    CONSTRAINT ck_biz_trail_source CHECK (source IN ('USER', 'SYSTEM')),
    CONSTRAINT ck_biz_trail_visibility CHECK (visibility IN ('INTERNAL', 'SUPPLIER'))
);
CREATE INDEX idx_biz_trail_created ON biz_trail_record (created_at DESC, id DESC);
CREATE INDEX idx_biz_trail_project ON biz_trail_record (project_code);
CREATE INDEX idx_biz_trail_doc ON biz_trail_record (doc_type, doc_code);
CREATE INDEX idx_biz_trail_supplier ON biz_trail_record (supplier_code, visibility);
CREATE INDEX idx_biz_trail_kind ON biz_trail_record (kind);
COMMENT ON TABLE biz_trail_record IS '统一业务留痕 (四类记录共表; append-only; 业务变更同事务提交; ticket 02)';
COMMENT ON COLUMN biz_trail_record.kind IS '记录类型: SOURCE_DOC/FIELD_CHANGE/STATUS_CHANGE/CONFIRM_SNAPSHOT';
COMMENT ON COLUMN biz_trail_record.doc_type IS '单据类型 code (TrailDocTypeEnum)';
COMMENT ON COLUMN biz_trail_record.project_codes IS '多项目编号数组 JSONB (项目数据范围并集裁行)';
COMMENT ON COLUMN biz_trail_record.visibility IS 'INTERNAL 内部 / SUPPLIER 供应商可见 (仅匹配 supplier_code 的供应商会话)';
COMMENT ON COLUMN biz_trail_record.occurred_on IS '业务发生日期 (与 created_at 操作时间分开; 缺失留空待核实)';
COMMENT ON COLUMN biz_trail_record.payload IS '四类记录类型化内容 JSONB';
