-- =====================================================================
-- V473__base_operating_adjustment.sql — 基地经营微调层（append-only, ticket 12）
--   * base_operating_adjustment: 按「基地 × 归属月 × 支出分类」追加带正负号金额与必填原因的经营微调记录
--     - 严格 append-only（无 updated_* / deleted，禁 UPDATE/DELETE）
--     - 无任何指向 base_operating_expense 的外键，绝不修改原单审批金额或财务实付流水
-- =====================================================================

CREATE TABLE IF NOT EXISTS base_operating_adjustment (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by        BIGINT,
    created_at        TIMESTAMP,
    base_id           BIGINT         NOT NULL,
    base_name         VARCHAR(120)   NOT NULL DEFAULT '',
    attribution_month VARCHAR(7)     NOT NULL,
    category_id       BIGINT         NOT NULL,
    category_name     VARCHAR(60)    NOT NULL,
    amount            NUMERIC(18, 2) NOT NULL CHECK (amount <> 0),
    reason            TEXT           NOT NULL,
    operator_id       BIGINT,
    operator_name     VARCHAR(80)    NOT NULL DEFAULT ''
);

CREATE INDEX IF NOT EXISTS idx_base_op_adjustment_base_month
    ON base_operating_adjustment (base_id, attribution_month, id);

CREATE INDEX IF NOT EXISTS idx_base_op_adjustment_category
    ON base_operating_adjustment (category_id, id);

COMMENT ON TABLE base_operating_adjustment IS
    '基地经营微调层（append-only 禁改删；按基地×归属月×分类记录正负金额与必填原因，无支出原单外键）';
