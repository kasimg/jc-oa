-- =====================================================================
-- V381__customer_settlement_finance_gross_total__customer_settlement_finance_gross_total.sql — 客户结算授权财务与含税总额模式
--   (operating-accounts ticket 01)
--   * settle_customer.settlement_mode: detail 按客户计价行明细 / gross 含税总额直接登记;
--     存量行默认 detail (明细模式); 含税总额模式仅写 amount_total, 不生成/不反推明细行;
--   * settle_customer_finance_grant: 财务人员对项目的显式客户结算授权
--     (project_id × user_id 唯一有效行); 财务基线且命中本表才可录改客户结算,
--     项目商务负责人与 admin 仍按原业务闸放行。
-- =====================================================================

ALTER TABLE settle_customer ADD COLUMN settlement_mode VARCHAR(16) NOT NULL DEFAULT 'detail';
ALTER TABLE settle_customer ADD CONSTRAINT ck_settle_customer_settlement_mode
    CHECK (settlement_mode IN ('detail', 'gross'));
COMMENT ON COLUMN settle_customer.settlement_mode IS
    '录入模式: detail 按客户计价行明细 / gross 含税总额直接登记 (含税总额仅入 amount_total)';

CREATE TABLE settle_customer_finance_grant (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id      BIGINT       NOT NULL,
    user_id         BIGINT       NOT NULL,
    user_name       VARCHAR(128) NOT NULL DEFAULT '',
    granted_by      BIGINT,
    granted_by_name VARCHAR(128) NOT NULL DEFAULT '',
    created_by      BIGINT,
    created_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by      BIGINT,
    updated_at      TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted         BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_settle_customer_finance_grant_project_user
    ON settle_customer_finance_grant (project_id, user_id) WHERE deleted = FALSE;
CREATE INDEX idx_settle_customer_finance_grant_user
    ON settle_customer_finance_grant (user_id) WHERE deleted = FALSE;
COMMENT ON TABLE settle_customer_finance_grant IS
    '客户结算财务项目级显式授权 (财务基线 + 授该项目才可录入/更正客户结算)';
COMMENT ON COLUMN settle_customer_finance_grant.project_id IS '项目 (prj_project.id)';
COMMENT ON COLUMN settle_customer_finance_grant.user_id IS '获授权财务人员 (sys_user.id)';
COMMENT ON COLUMN settle_customer_finance_grant.user_name IS '授权时财务人员显示名快照';
COMMENT ON COLUMN settle_customer_finance_grant.granted_by IS '授权操作人 (sys_user.id)';
COMMENT ON COLUMN settle_customer_finance_grant.granted_by_name IS '授权操作人显示名快照';
