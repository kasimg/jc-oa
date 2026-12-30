-- =====================================================================
-- V356__customer_settle_periods.sql — 客户结算期、归属月与历史归属快照 (reconcile ticket 03)
--   * 同一客户共用一种客户结算周期 (周结/自然月结/自定义跨月区间), 存 settle_customer_cycle
--     (customer_id 唯一), 覆盖该客户全部项目与客户计价行;
--   * settle_customer 由「项目×月份唯一覆盖」改为逐笔结算期:
--       start_on / end_on 客户结算期起止日期 (存量仅有月份者留空待核实);
--       同项目同一起止日期只允许一笔有效记录 (部分唯一索引), 同月可保留多期;
--       snapshot_* 保存业务发生时的客户/项目/行业/标签/负责人归属 (主档调整不回写);
--       version / source (CURRENT / LEGACY) 供留痕与待核实标注;
--   * 存量行沿用 period 为归属月, 原始起止日期/历史归属留空, source='LEGACY', 不推测不回填。
-- =====================================================================

CREATE TABLE settle_customer_cycle (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  BIGINT      NOT NULL,
    cycle_type   VARCHAR(16) NOT NULL DEFAULT 'monthly',
    start_day    SMALLINT,
    end_day      SMALLINT,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted      BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_settle_customer_cycle_type CHECK (cycle_type IN ('weekly', 'monthly', 'custom')),
    CONSTRAINT ck_settle_customer_cycle_days CHECK (
        cycle_type <> 'custom'
        OR (start_day BETWEEN 1 AND 31 AND end_day BETWEEN 1 AND 31))
);
CREATE UNIQUE INDEX uk_settle_customer_cycle_customer ON settle_customer_cycle (customer_id)
    WHERE deleted = FALSE;
COMMENT ON TABLE settle_customer_cycle IS '客户结算周期 (同一客户共用一种规则: 周结/自然月结/自定义跨月区间)';
COMMENT ON COLUMN settle_customer_cycle.customer_id IS '客户 (cus_customer.id; 覆盖该客户全部项目与客户计价行)';
COMMENT ON COLUMN settle_customer_cycle.cycle_type IS 'weekly 周结 / monthly 自然月结 / custom 自定义跨月区间';
COMMENT ON COLUMN settle_customer_cycle.start_day IS '自定义区间起始日 (1~31, 如 21)';
COMMENT ON COLUMN settle_customer_cycle.end_day IS '自定义区间结束日 (1~31, 如 20 = 次月 20 日)';

ALTER TABLE settle_customer ADD COLUMN start_on DATE;
ALTER TABLE settle_customer ADD COLUMN end_on DATE;
ALTER TABLE settle_customer ADD COLUMN snapshot_customer_id BIGINT;
ALTER TABLE settle_customer ADD COLUMN snapshot_customer_name VARCHAR(200);
ALTER TABLE settle_customer ADD COLUMN snapshot_customer_short VARCHAR(200);
ALTER TABLE settle_customer ADD COLUMN snapshot_project_code VARCHAR(50);
ALTER TABLE settle_customer ADD COLUMN snapshot_project_name VARCHAR(200);
ALTER TABLE settle_customer ADD COLUMN snapshot_industry VARCHAR(100);
ALTER TABLE settle_customer ADD COLUMN snapshot_tags JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE settle_customer ADD COLUMN snapshot_owner VARCHAR(200);
ALTER TABLE settle_customer ADD COLUMN snapshot_owners JSONB NOT NULL DEFAULT '[]'::jsonb;
ALTER TABLE settle_customer ADD COLUMN snapshot_pm VARCHAR(200);
ALTER TABLE settle_customer ADD COLUMN snapshot_at TIMESTAMPTZ;
ALTER TABLE settle_customer ADD COLUMN version INTEGER NOT NULL DEFAULT 1;
ALTER TABLE settle_customer ADD COLUMN source VARCHAR(16) NOT NULL DEFAULT 'CURRENT';

ALTER TABLE settle_customer ADD CONSTRAINT ck_settle_customer_period_dates CHECK (
    (start_on IS NULL AND end_on IS NULL)
    OR (start_on IS NOT NULL AND end_on IS NOT NULL AND end_on >= start_on));
ALTER TABLE settle_customer ADD CONSTRAINT ck_settle_customer_source CHECK (source IN ('CURRENT', 'LEGACY'));

DROP INDEX IF EXISTS uk_settle_customer_project_period;
CREATE INDEX idx_settle_customer_project_period ON settle_customer (project_id, period)
    WHERE deleted = FALSE;
CREATE UNIQUE INDEX uk_settle_customer_project_dates
    ON settle_customer (project_id, start_on, end_on)
    WHERE deleted = FALSE AND start_on IS NOT NULL AND end_on IS NOT NULL;

-- 存量仅有月份记录: 沿用 period 为归属月, 起止日期/历史归属留空待核实 (不按当前主档或当前人员填补)
UPDATE settle_customer SET source = 'LEGACY' WHERE start_on IS NULL;

COMMENT ON COLUMN settle_customer.period IS '客户结算归属月 YYYY-MM (商务人工指定; 不按起止日期推算)';
COMMENT ON COLUMN settle_customer.start_on IS '客户结算期开始日期 (存量仅月份记录留空待核实)';
COMMENT ON COLUMN settle_customer.end_on IS '客户结算期结束日期 (存量仅月份记录留空待核实)';
COMMENT ON COLUMN settle_customer.snapshot_customer_id IS '业务发生时客户 id 快照';
COMMENT ON COLUMN settle_customer.snapshot_customer_name IS '业务发生时客户名称快照';
COMMENT ON COLUMN settle_customer.snapshot_customer_short IS '业务发生时客户简称快照';
COMMENT ON COLUMN settle_customer.snapshot_project_code IS '业务发生时项目编号快照';
COMMENT ON COLUMN settle_customer.snapshot_project_name IS '业务发生时项目名称快照';
COMMENT ON COLUMN settle_customer.snapshot_industry IS '业务发生时行业归属快照';
COMMENT ON COLUMN settle_customer.snapshot_tags IS '业务发生时项目标签快照 JSONB';
COMMENT ON COLUMN settle_customer.snapshot_owner IS '业务发生时商务负责人主值快照';
COMMENT ON COLUMN settle_customer.snapshot_owners IS '业务发生时商务负责人名单快照 JSONB';
COMMENT ON COLUMN settle_customer.snapshot_pm IS '业务发生时项目负责人快照';
COMMENT ON COLUMN settle_customer.snapshot_at IS '归属快照采集时间';
COMMENT ON COLUMN settle_customer.version IS '单据版本 (更正递增, 供统一业务时间线记录)';
COMMENT ON COLUMN settle_customer.source IS 'CURRENT 新录入 / LEGACY 存量仅月份记录';
