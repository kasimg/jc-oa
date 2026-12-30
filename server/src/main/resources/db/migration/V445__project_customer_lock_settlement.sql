-- =====================================================================
-- V445__project_customer_lock_settlement.sql — 结算事实永久锁定所属客户 (ADR 0014 / ticket 03)
--   * lock_type supplier_settle_submit: 供应商结算申请曾正式提交 (直接发起/草稿提交/修改重提).
--     当前申请状态或流转步骤 (action 1~6; action 0 存草稿不算) 可查时以当前为准; 物理删后的
--     可追溯历史: 项目留痕「发起结算申请」(直接发起) / 统一留痕 settle_apply SUBMIT /
--     历史计价台账 execution_settlement event SUBMIT|DRAFT_SUBMIT|RESUBMIT.
--     仅存草稿创建记录 (存结算草稿 / CREATE / 状态 0 且无提交步骤) 不落锁定事实.
--   * lock_type customer_settle: 曾录入客户结算 (明细与含税总额均算, 无明细按头行判断);
--     当前/软删 settle_customer 头行 + 历史计价台账 customer_settlement(_gross) + 统一留痕 CREATE/CORRECT.
--     仅配置项目默认结算周期 (settle_project_cycle) 不落锁定事实.
--   * 证据缺口 supplier_settle_pre_trail: 2026-12-25 业务留痕/历史计价台账上线前, 草稿曾可
--     「提交→撤回→删除」且仅留项目存草稿记录; 存在旧存结算草稿记录、草稿已不在库且无提交证据时,
--     无法还原是否曾提交, 如实记缺口, 不据此补写锁定事实. 更早无任何留痕的已删申请无法按项目识别,
--     同样不臆造事实.
--   * 存量回填幂等可重放 (ON CONFLICT DO NOTHING).
-- =====================================================================

-- ---------- 供应商结算曾正式提交 ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'supplier_settle_submit', 'migration_settle_apply'
  FROM prj_project p
  JOIN settle_apply a ON a.project_id = p.id
 WHERE p.deleted = FALSE
   AND (
       a.status <> 0
       OR EXISTS (
           SELECT 1 FROM settle_apply_step s
            WHERE s.apply_id = a.id AND s.action IN (1, 2, 3, 4, 5, 6)
       )
   )
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'supplier_settle_submit', 'migration_project_log'
  FROM prj_project p
  JOIN prj_change_log c ON c.project_id = p.id
 WHERE p.deleted = FALSE
   AND c.action = '发起结算申请'
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'supplier_settle_submit', 'migration_trail'
  FROM prj_project p
  JOIN biz_trail_record t
    ON t.project_code = p.code OR t.project_codes @> jsonb_build_array(p.code)
 WHERE p.deleted = FALSE
   AND t.doc_type = 'settle_apply'
   AND t.kind = 'STATUS_CHANGE'
   AND t.action = 'SUBMIT'
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'supplier_settle_submit', 'migration_pricing_history'
  FROM prj_project p
  JOIN pricing_history h ON h.project_id = p.id
 WHERE p.deleted = FALSE
   AND h.side = 'execution'
   AND h.entry_kind = 'execution_settlement'
   AND h.snapshot ->> 'event' IN ('SUBMIT', 'DRAFT_SUBMIT', 'RESUBMIT')
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 曾录入客户结算 ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'customer_settle', 'migration_settle_customer'
  FROM prj_project p
  JOIN settle_customer c ON c.project_id = p.id
 WHERE p.deleted = FALSE
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'customer_settle', 'migration_pricing_history'
  FROM prj_project p
  JOIN pricing_history h ON h.project_id = p.id
 WHERE p.deleted = FALSE
   AND h.side = 'customer'
   AND h.entry_kind IN ('customer_settlement', 'customer_settlement_gross')
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'customer_settle', 'migration_trail'
  FROM prj_project p
  JOIN biz_trail_record t
    ON t.project_code = p.code OR t.project_codes @> jsonb_build_array(p.code)
 WHERE p.deleted = FALSE
   AND t.doc_type = 'customer_settlement'
   AND t.action IN ('CREATE', 'CORRECT')
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 证据缺口: 留痕上线前已删草稿无法还原是否曾提交 ----------
INSERT INTO prj_customer_lock_gap (project_id, gap_type, detail)
SELECT DISTINCT p.id, 'supplier_settle_pre_trail',
       '存在留痕上线前的结算草稿创建记录且草稿已删除、无提交证据；若曾提交后撤回再删除草稿，现有证据无法还原'
  FROM prj_project p
  JOIN prj_change_log c ON c.project_id = p.id
 WHERE p.deleted = FALSE
   AND c.action = '存结算草稿'
   AND c.created_at < TIMESTAMPTZ '2026-12-25 00:00:00+08'
   AND NOT EXISTS (SELECT 1 FROM settle_apply a WHERE a.project_id = p.id)
   AND NOT EXISTS (SELECT 1 FROM prj_customer_lock f WHERE f.project_id = p.id)
ON CONFLICT (project_id, gap_type) DO NOTHING;
