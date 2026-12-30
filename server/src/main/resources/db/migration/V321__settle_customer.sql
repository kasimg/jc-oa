-- =====================================================================
-- V321__settle_customer.sql — 客户结算 (项目×月份唯一 + 明细快照)
--   依据 docs/任务计划-settle-customer-2026-12-18.md §3.3:
--     * settle_customer: 客户结算头 (项目×月份唯一, 仅项目商务负责人/管理员录改看)
--     * settle_customer_line: 明细快照 (按项目客户侧计价组合行生成, 保存时快照行内容)
--   双表均 BaseEntity 审计列 + deleted 逻辑删 (物理删走 MyBatis 逻辑删)。
-- =====================================================================

CREATE TABLE settle_customer (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id   BIGINT        NOT NULL,
    period       VARCHAR(7)    NOT NULL,
    amount_total NUMERIC(16,2) NOT NULL DEFAULT 0,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted      BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_settle_customer_project_period ON settle_customer (project_id, period)
    WHERE deleted = FALSE;
COMMENT ON TABLE settle_customer IS '客户结算记录 (项目×月份唯一; 同月再保存覆盖; 无审批流不删除)';
COMMENT ON COLUMN settle_customer.project_id IS '项目 (prj_project.id)';
COMMENT ON COLUMN settle_customer.period IS '结算月份 YYYY-MM (仅当月及以前)';
COMMENT ON COLUMN settle_customer.amount_total IS '明细金额合计 Σamount';

CREATE TABLE settle_customer_line (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id        BIGINT        NOT NULL,
    combination_row_id BIGINT,
    customer_stage_id  VARCHAR(64),
    customer_stage_name VARCHAR(200),
    stage              VARCHAR(100),
    data_type          VARCHAR(100),
    unit               VARCHAR(50),
    queue              VARCHAR(100),
    pricing_remark     VARCHAR(500),
    ar_price           NUMERIC(14,4),
    qty                NUMERIC(18,4) NOT NULL DEFAULT 0,
    amount             NUMERIC(16,2) NOT NULL DEFAULT 0,
    remark             VARCHAR(500),
    sort_no            INT           NOT NULL DEFAULT 0,
    created_by         BIGINT,
    created_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by         BIGINT,
    updated_at         TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted            BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_settle_customer_line ON settle_customer_line (customer_id, sort_no);
CREATE UNIQUE INDEX uk_settle_customer_line_combo ON settle_customer_line (customer_id, combination_row_id)
    WHERE deleted = FALSE AND combination_row_id IS NOT NULL;
COMMENT ON TABLE settle_customer_line IS '客户结算明细快照 (保存时按项目客户侧计价组合行顺序生成)';
COMMENT ON COLUMN settle_customer_line.customer_id IS '所属客户结算记录 (settle_customer.id)';
COMMENT ON COLUMN settle_customer_line.combination_row_id IS '计价组合行 (prj_pricing.id)';
COMMENT ON COLUMN settle_customer_line.customer_stage_id IS '客户环节 id 快照 (prj_customer_stage.id)';
COMMENT ON COLUMN settle_customer_line.customer_stage_name IS '客户环节名称快照';
COMMENT ON COLUMN settle_customer_line.stage IS '执行环节快照';
COMMENT ON COLUMN settle_customer_line.data_type IS '数据类型快照';
COMMENT ON COLUMN settle_customer_line.unit IS '计价单位快照';
COMMENT ON COLUMN settle_customer_line.queue IS '队列快照 (取自组合行 prj_pricing.queue)';
COMMENT ON COLUMN settle_customer_line.pricing_remark IS '计价备注快照 (取自组合行 prj_pricing.remark)';
COMMENT ON COLUMN settle_customer_line.ar_price IS '承接价 AR 快照 (可空 = 价未定)';
COMMENT ON COLUMN settle_customer_line.qty IS '数量 (手填, 默认 0)';
COMMENT ON COLUMN settle_customer_line.amount IS '金额 = round(qty×ar, 2, HALF_UP)';
COMMENT ON COLUMN settle_customer_line.remark IS '行备注';
COMMENT ON COLUMN settle_customer_line.sort_no IS '快照顺序 (项目客户侧计价组合行顺序)';
