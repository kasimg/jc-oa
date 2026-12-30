-- =====================================================================
-- V386__pricing_history_ledger__pricing_history_ledger.sql — 历史计价台账 (operating-accounts ticket 06)
--   * 新建 pricing_history: 独立于项目月度对账台账的历史计价事实表, 客户侧/执行侧各自
--     保留业务时间、交易方、项目及行业、负责人、环节、数据类型、计价单位、队列、结构化计价条件、
--     原始备注、来源单据与行引用、适用期间、金额/单价字段、计算依据、完整快照与缺失标记;
--     dedup_key 唯一索引保证重复保存/重试幂等, 调价与更正只追加新版本行 (不改写旧账).
--   * 菜单权限树: menu:pricingHistory (主业务 grp:G1, path=pricinghistory) + page:pricingHistory
--     + act:pricingHistory.export; admin/business/finance/pdirector/bdirector/gm/odirector 勾
--     menu+page+导出点, pm 仅 menu+page (执行侧只读, 无客户侧与导出), employee/hr/supplier 不授.
--   * fieldAcl 基线: pricingHistory.arPrice / customerAmount / customerName 登记默认 HIDE,
--     七个 money 基线 (business/bdirector/admin/finance/gm/pdirector/odirector) 录 VISIBLE;
--     pm/employee/hr/supplier 吃默认 HIDE 或整键拦除 (承接单价/客户结算价/客户全称不外泄).
--   * 与 server/db/seed/auth.sql 尾部 §34 同值 (V48 双写纪律), 重放幂等.
-- =====================================================================

CREATE TABLE pricing_history (
    id                   BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    side                 VARCHAR(16)  NOT NULL CHECK (side IN ('customer', 'execution')),
    entry_kind           VARCHAR(40)  NOT NULL,
    biz_date             DATE,
    period               VARCHAR(20)  NOT NULL DEFAULT '',
    applicable_from      DATE,
    applicable_to        DATE,
    counterparty_id      BIGINT,
    counterparty_name    VARCHAR(200) NOT NULL DEFAULT '',
    customer_id          BIGINT,
    customer_name        VARCHAR(200) NOT NULL DEFAULT '',
    supplier_id          BIGINT,
    supplier_name        VARCHAR(200) NOT NULL DEFAULT '',
    project_id           BIGINT,
    project_code         VARCHAR(64)  NOT NULL DEFAULT '',
    project_name         VARCHAR(200) NOT NULL DEFAULT '',
    industry             VARCHAR(100) NOT NULL DEFAULT '',
    owner                VARCHAR(128) NOT NULL DEFAULT '',
    pm                   VARCHAR(128) NOT NULL DEFAULT '',
    stage                VARCHAR(100) NOT NULL DEFAULT '',
    data_type            VARCHAR(100) NOT NULL DEFAULT '',
    unit                 VARCHAR(50)  NOT NULL DEFAULT '',
    queue                VARCHAR(100) NOT NULL DEFAULT '',
    conditions           JSONB        NOT NULL DEFAULT '[]'::jsonb,
    raw_note             TEXT         NOT NULL DEFAULT '',
    source_doc_kind      VARCHAR(40)  NOT NULL DEFAULT '',
    source_doc_id        BIGINT,
    source_doc_code      VARCHAR(64)  NOT NULL DEFAULT '',
    source_line_ref      VARCHAR(80)  NOT NULL DEFAULT '',
    source_version       INTEGER      NOT NULL DEFAULT 1,
    customer_pricing_id  BIGINT,
    execution_detail_id  BIGINT,
    ar_price             NUMERIC(20,8),
    customer_amount      NUMERIC(16,2),
    est_qty              NUMERIC(20,6),
    qty                  NUMERIC(20,6),
    exec_ref_price       NUMERIC(20,8),
    exec_settle_price    NUMERIC(20,8),
    price_basis          VARCHAR(500) NOT NULL DEFAULT '',
    manual_override      BOOLEAN      NOT NULL DEFAULT FALSE,
    coef                 INTEGER,
    bonus                NUMERIC(16,2),
    final_amount         NUMERIC(16,2),
    price_field          VARCHAR(64)  NOT NULL DEFAULT '',
    price_before         NUMERIC(20,8),
    price_after          NUMERIC(20,8),
    effective_at         TIMESTAMPTZ,
    operator_name        VARCHAR(128) NOT NULL DEFAULT '',
    change_reason        VARCHAR(500) NOT NULL DEFAULT '',
    calc_basis           JSONB        NOT NULL DEFAULT '{}'::jsonb,
    snapshot             JSONB        NOT NULL DEFAULT '{}'::jsonb,
    missing              JSONB        NOT NULL DEFAULT '[]'::jsonb,
    dedup_key            VARCHAR(255) NOT NULL,
    created_by           BIGINT,
    created_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by           BIGINT,
    updated_at           TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted              BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_pricing_history_dedup ON pricing_history (dedup_key) WHERE deleted = FALSE;
CREATE INDEX idx_pricing_history_project ON pricing_history (project_id) WHERE deleted = FALSE;
CREATE INDEX idx_pricing_history_biz_date ON pricing_history (biz_date DESC, id DESC) WHERE deleted = FALSE;
CREATE INDEX idx_pricing_history_side ON pricing_history (side) WHERE deleted = FALSE;
COMMENT ON TABLE pricing_history IS '历史计价台账 (客户侧/执行侧报价、参考价、结算与调价留痕; 独立于项目月度对账台账)';
COMMENT ON COLUMN pricing_history.side IS 'customer 客户侧 / execution 执行侧';
COMMENT ON COLUMN pricing_history.entry_kind IS '记录类型: inquiry_quote/customer_pricing/customer_settlement/customer_settlement_gross/execution_detail/supplier_reference/execution_settlement/price_change';
COMMENT ON COLUMN pricing_history.ar_price IS '客户侧单价 (承接单价/客户结算单价/询价报价单价; 对无客户侧权限角色隐藏)';
COMMENT ON COLUMN pricing_history.customer_amount IS '客户侧金额 (报价金额/客户结算金额/客户含税总额; 对无客户侧权限角色隐藏)';
COMMENT ON COLUMN pricing_history.exec_ref_price IS '执行参考价 (项目执行参考价/供应商时段参考价快照)';
COMMENT ON COLUMN pricing_history.exec_settle_price IS '执行结算单价 (项目经理确认的实际单价)';
COMMENT ON COLUMN pricing_history.price_basis IS '取价依据 (供应商时段参考价/项目执行参考价/未知)';
COMMENT ON COLUMN pricing_history.snapshot IS '来源单据完整快照 JSONB (历史只追加, 后续配置变更不改写)';
COMMENT ON COLUMN pricing_history.missing IS '缺失标记数组 JSONB (旧价/取价来源/明细归属未知时显式标缺, 不用现价补填)';
COMMENT ON COLUMN pricing_history.dedup_key IS '分层精确判重键 (同侧同单同行同版本幂等; 不同客户计价行下的相同执行明细独立)';

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '历史计价台账', 1, 'pricinghistory', 'pricinghistory/index', 'menu:pricingHistory', 'history', 36, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:pricingHistory');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '历史计价台账页（报价、参考价、结算与调价追溯）', 1, NULL, NULL, 'page:pricingHistory', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:pricingHistory'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:pricingHistory');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '导出历史计价台账当前筛选结果', 2, 'act:pricingHistory.export', 10, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:pricingHistory'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:pricingHistory.export');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:pricingHistory', 'page:pricingHistory', 'act:pricingHistory.export')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector', 'pm')
   AND r.deleted = FALSE
   AND m.perms IN ('menu:pricingHistory', 'page:pricingHistory')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:pricingHistory.export'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["menu:pricingHistory", "page:pricingHistory"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector', 'pm')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["menu:pricingHistory"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:pricingHistory.export"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:pricingHistory.export"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "pricingHistory.arPrice":"VISIBLE",
     "pricingHistory.customerAmount":"VISIBLE",
     "pricingHistory.customerName":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');
