-- =====================================================================
-- V387__project_forecast_accounting__project_forecast_accounting.sql — 项目全期预估与经营核算状态 (operating-accounts ticket 07)
--   * prj_forecast_original: 收入/支出各自的全期原始预估 (不可覆盖), 含业务依据;
--     unknown=true 表示依据缺失标为未知, 不用零补齐; 无行 = 尚未录入。
--   * prj_forecast_adjustment: 剩余预估调整历史 (append-only), 每次保留新剩余金额/unknown/
--     依据/操作人/时间; 最新一条即当前剩余预估 (只覆盖尚未确认部分), 不与原始预估混用。
--   * prj_accounting_confirm: 经营核算状态的人工确认项 (收入/供应商成本/其他费用),
--     用于无相应业务发生时明确确认「已确认/无此项」, 与业务事实自动确认取并集。
--   * prj_accounting_snapshot: 受影响项目重算结果快照 (用于比对并写入业务时间线变更历史);
--     读侧仍按业务事实实时计算, 快照只承载留痕比对。全期预估不入应收应付, 不逐月相加。
--   * 权限: 写点 act:projectForecast.edit 挂 page:project (admin/finance/business/三总监),
--     读键 projectForecast 经 @PolicyKey 生成; 供应商整键不发, mine 按项目并集裁行。
--     fieldAcl: 收入侧预估/已确认/剩余/最新/偏差、预计结余、已确认结余、结果判定与收入调整历史
--     登记 HIDE (默认仅七个 money 基线可见, 项目经理/执行侧看不到客户收入与隐藏利润);
--     支出侧金额与支出调整历史登记 VISIBLE (沿用对账台账执行侧可见口径)。
--   * 幂等: CREATE TABLE/INDEX IF NOT EXISTS; 菜单/授权/载体/字段基线幂等追加;
--     与 server/db/seed/auth.sql 尾部 §35 同值 (V48 双写纪律), 重放不重复。
-- =====================================================================

CREATE TABLE IF NOT EXISTS prj_forecast_original (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id    BIGINT        NOT NULL,
    kind          VARCHAR(16)   NOT NULL,
    amount        NUMERIC(16,2),
    unknown       BOOLEAN       NOT NULL DEFAULT FALSE,
    basis         TEXT          NOT NULL DEFAULT '',
    operator_name VARCHAR(128)  NOT NULL DEFAULT '',
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_prj_forecast_original_kind CHECK (kind IN ('revenue', 'expense')),
    CONSTRAINT ck_prj_forecast_original_amount CHECK (amount IS NULL OR amount >= 0),
    CONSTRAINT ck_prj_forecast_original_known CHECK (unknown OR amount IS NOT NULL)
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_prj_forecast_original_project_kind
    ON prj_forecast_original (project_id, kind);
COMMENT ON TABLE prj_forecast_original IS '项目全期原始预估 (收入/支出各一行, 不可覆盖; unknown=依据缺失标为未知)';
COMMENT ON COLUMN prj_forecast_original.kind IS 'revenue 收入预估 / expense 支出预估';
COMMENT ON COLUMN prj_forecast_original.amount IS '原始预估金额 (到分; unknown=true 时为 NULL)';
COMMENT ON COLUMN prj_forecast_original.basis IS '业务依据 (录入时说明)';
COMMENT ON COLUMN prj_forecast_original.operator_name IS '录入时操作人显示名快照';

CREATE TABLE IF NOT EXISTS prj_forecast_adjustment (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id    BIGINT        NOT NULL,
    kind          VARCHAR(16)   NOT NULL,
    amount        NUMERIC(16,2),
    unknown       BOOLEAN       NOT NULL DEFAULT FALSE,
    basis         TEXT          NOT NULL DEFAULT '',
    operator_name VARCHAR(128)  NOT NULL DEFAULT '',
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_prj_forecast_adjustment_kind CHECK (kind IN ('revenue', 'expense')),
    CONSTRAINT ck_prj_forecast_adjustment_amount CHECK (amount IS NULL OR amount >= 0),
    CONSTRAINT ck_prj_forecast_adjustment_known CHECK (unknown OR amount IS NOT NULL)
);
CREATE INDEX IF NOT EXISTS idx_prj_forecast_adjustment_project
    ON prj_forecast_adjustment (project_id, kind, id);
COMMENT ON TABLE prj_forecast_adjustment IS '剩余预估调整历史 (append-only; 最新一条为当前剩余预估, 只覆盖尚未确认部分)';
COMMENT ON COLUMN prj_forecast_adjustment.amount IS '本次调整后的剩余预估金额 (到分; unknown=true 时为 NULL)';
COMMENT ON COLUMN prj_forecast_adjustment.basis IS '本次调整依据 (必填)';
COMMENT ON COLUMN prj_forecast_adjustment.operator_name IS '调整操作人显示名快照';

CREATE TABLE IF NOT EXISTS prj_accounting_confirm (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id    BIGINT        NOT NULL,
    item          VARCHAR(24)   NOT NULL,
    basis         TEXT          NOT NULL DEFAULT '',
    operator_name VARCHAR(128)  NOT NULL DEFAULT '',
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_prj_accounting_confirm_item CHECK (item IN ('revenue', 'supplier_cost', 'other_expense'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_prj_accounting_confirm_project_item
    ON prj_accounting_confirm (project_id, item);
COMMENT ON TABLE prj_accounting_confirm IS '经营核算状态人工确认项 (无相应业务发生时确认已确认/无此项; 与业务事实自动确认取并集)';
COMMENT ON COLUMN prj_accounting_confirm.item IS 'revenue 收入 / supplier_cost 供应商成本 / other_expense 其他费用';
COMMENT ON COLUMN prj_accounting_confirm.basis IS '确认依据 (必填)';

CREATE TABLE IF NOT EXISTS prj_accounting_snapshot (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id       BIGINT        NOT NULL,
    result_json      JSONB         NOT NULL DEFAULT '{}'::jsonb,
    accounting_state VARCHAR(16)   NOT NULL DEFAULT '',
    created_by       BIGINT,
    created_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by       BIGINT,
    updated_at       TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted          BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_prj_accounting_snapshot_project
    ON prj_accounting_snapshot (project_id) WHERE deleted = FALSE;
COMMENT ON TABLE prj_accounting_snapshot IS '项目经营核算重算结果快照 (仅供变更比对与时间线留痕; 读侧实时计算)';
COMMENT ON COLUMN prj_accounting_snapshot.result_json IS '重算结果规范化 JSON (money 字符串/布尔/月份数组/状态码)';
COMMENT ON COLUMN prj_accounting_snapshot.accounting_state IS '最近一次重算得到的经营核算状态码';

-- ---------- 权限树: 写点 act:projectForecast.edit 挂 page:project ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '维护项目全期预估与核算确认', 2, 'act:projectForecast.edit', 40, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:project'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:projectForecast.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('admin', 'finance', 'business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:projectForecast.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:projectForecast.edit"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'finance', 'business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:projectForecast.edit"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "projectForecast.revenueOriginalAmount":"VISIBLE",
     "projectForecast.revenueOriginalBasis":"VISIBLE",
     "projectForecast.revenueConfirmedAmount":"VISIBLE",
     "projectForecast.revenueRemainingAmount":"VISIBLE",
     "projectForecast.revenueRemainingBasis":"VISIBLE",
     "projectForecast.revenueLatestAmount":"VISIBLE",
     "projectForecast.revenueDeviationAmount":"VISIBLE",
     "projectForecast.revenueAdjustments":"VISIBLE",
     "projectForecast.expectedBalanceAmount":"VISIBLE",
     "projectForecast.confirmedBalanceAmount":"VISIBLE",
     "projectForecast.resultState":"VISIBLE",
     "projectForecast.resultStateText":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');
