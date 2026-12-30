-- =====================================================================
-- V455__prj_pricing_base_mount.sql — 项目执行计价明细挂载基地与参考价 (ticket 03)
--   * prj_pricing_base: 执行计价明细 × 基地挂载与独立高精执行参考价 (ap_price NUMERIC(20,8))
--     同一执行计价明细可同时挂载多个供应商与多个基地，各自维护执行参考价与调价留痕
--   * pricing_history: 补充 base_id / base_name 列区分执行侧基地参考价与调价记录
-- =====================================================================

CREATE TABLE IF NOT EXISTS prj_pricing_base (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by          BIGINT,
    created_at          TIMESTAMP,
    updated_by          BIGINT,
    updated_at          TIMESTAMP,
    deleted             BOOLEAN        NOT NULL DEFAULT FALSE,
    project_id          BIGINT         NOT NULL,
    execution_detail_id BIGINT         NOT NULL,
    base_id             BIGINT         NOT NULL,
    customer_pricing_id BIGINT,
    ap_price            NUMERIC(20, 8),
    sort_no             INTEGER        NOT NULL DEFAULT 0,
    CONSTRAINT ck_prj_pricing_base_ap_price CHECK (ap_price IS NULL OR ap_price >= 0)
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_prj_pricing_base_detail_base
    ON prj_pricing_base (project_id, execution_detail_id, base_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_prj_pricing_base_detail
    ON prj_pricing_base (execution_detail_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_prj_pricing_base_base
    ON prj_pricing_base (base_id) WHERE deleted = FALSE;

COMMENT ON TABLE prj_pricing_base IS
    '项目执行计价明细挂载基地及独立执行参考价 (ticket 03)';
COMMENT ON COLUMN prj_pricing_base.execution_detail_id IS
    '执行计价明细 id (prj_pricing.id, supplier_id IS NULL)';
COMMENT ON COLUMN prj_pricing_base.ap_price IS
    '基地执行参考价 (NUMERIC(20,8) 高精度，NULL 表示价未定或改单位后已清空)';

ALTER TABLE pricing_history
    ADD COLUMN IF NOT EXISTS base_id BIGINT;
ALTER TABLE pricing_history
    ADD COLUMN IF NOT EXISTS base_name VARCHAR(200) NOT NULL DEFAULT '';

COMMENT ON COLUMN pricing_history.base_id IS
    '基地快照 id (执行侧基地参考价/调价)';
COMMENT ON COLUMN pricing_history.base_name IS
    '基地名称快照';
