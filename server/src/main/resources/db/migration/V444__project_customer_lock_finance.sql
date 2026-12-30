-- =====================================================================
-- V444__project_customer_lock_finance.sql — 项目所属客户永久锁定财务事实存量回填 (ADR 0014 / ticket 04)
--   * 类型追加: reimbursement 项目报销 / project_expense 项目专项费用 / invoice 开票 /
--     receivable 应收 / receipt 客户回款 (V443 表与唯一键不变, 只追加事实行).
--   * 存量回填可追溯证据 (幂等, 可重放):
--       - reim_reimbursement (fee_type=1 且挂项目, 含已驳回/已删行);
--       - fin_expense (kind=project, 含已删/金额归零行) 与 fin_expense_log 前后快照归属历史;
--       - fin_invoice (销项, 含已删行) 与 biz_trail_record 销项时间线/改挂前项目;
--       - fin_receivable (含已删行) 与 biz_trail_record 应收时间线/改挂前项目;
--       - fin_receivable_receipt 回款行 + V358 前历史已回款应收 (status=2 或 received_on 非空)
--         + biz_trail_record 回款时间线.
--   * 证据缺口: 早期报销改关联项目仅有人工自由文本 reim_proj_log (无项目 id 结构化列),
--     无法可靠还原到具体项目, 不据此造锁定事实; 财务记录被物理清空且无历史留痕的同样无法还原.
-- =====================================================================

-- ---------- 项目报销 ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'reimbursement', 'migration_reim'
  FROM prj_project p
  JOIN reim_reimbursement r ON r.project_id = p.id
 WHERE p.deleted = FALSE
   AND r.fee_type = 1
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 项目专项费用: 当前行 + 归属历史快照 ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'project_expense', 'migration_expense'
  FROM prj_project p
  JOIN fin_expense e ON e.project_id = p.id
 WHERE p.deleted = FALSE
   AND e.kind = 'project'
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'project_expense', 'migration_expense_log'
  FROM fin_expense_log l
  CROSS JOIN LATERAL (VALUES (l.before_json), (l.after_json)) s(snap)
  JOIN prj_project p ON p.code = s.snap ->> 'project'
 WHERE p.deleted = FALSE
   AND s.snap ->> 'kind' = 'project'
   AND coalesce(s.snap ->> 'project', '') <> ''
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 开票: 销项发票行 + 业务时间线 (含改挂前项目) ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'invoice', 'migration_invoice'
  FROM prj_project p
  JOIN fin_invoice i ON i.project_id = p.id
 WHERE p.deleted = FALSE
   AND i.direction = 1
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'invoice', 'migration_invoice_trail'
  FROM prj_project p
  JOIN biz_trail_record b ON b.project_code = p.code
 WHERE p.deleted = FALSE
   AND b.doc_type = 'sales_invoice'
   AND b.project_code <> ''
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'invoice', 'migration_invoice_before'
  FROM biz_trail_record b
  CROSS JOIN LATERAL jsonb_array_elements(b.payload -> 'changes') c
  JOIN prj_project p ON p.code = c ->> 'before'
 WHERE p.deleted = FALSE
   AND b.doc_type = 'sales_invoice'
   AND b.kind = 'FIELD_CHANGE'
   AND jsonb_typeof(b.payload -> 'changes') = 'array'
   AND c ->> 'field' = 'project'
   AND coalesce(c ->> 'before', '') <> ''
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 应收: 应收单行 + 业务时间线 (含改挂前项目) ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'receivable', 'migration_receivable'
  FROM prj_project p
  JOIN fin_receivable r ON r.project_id = p.id
 WHERE p.deleted = FALSE
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'receivable', 'migration_receivable_trail'
  FROM prj_project p
  JOIN biz_trail_record b ON b.project_code = p.code
 WHERE p.deleted = FALSE
   AND b.doc_type = 'receivable'
   AND b.project_code <> ''
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'receivable', 'migration_receivable_before'
  FROM biz_trail_record b
  CROSS JOIN LATERAL jsonb_array_elements(b.payload -> 'changes') c
  JOIN prj_project p ON p.code = c ->> 'before'
 WHERE p.deleted = FALSE
   AND b.doc_type = 'receivable'
   AND b.kind = 'FIELD_CHANGE'
   AND jsonb_typeof(b.payload -> 'changes') = 'array'
   AND c ->> 'field' = 'project'
   AND coalesce(c ->> 'before', '') <> ''
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 客户回款: 回款行 + V358 前历史已回款应收 + 业务时间线 ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'receipt', 'migration_receipt'
  FROM prj_project p
  JOIN fin_receivable_receipt rr ON rr.project_id = p.id
 WHERE p.deleted = FALSE
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'receipt', 'migration_receipt_legacy'
  FROM prj_project p
  JOIN fin_receivable r ON r.project_id = p.id
 WHERE p.deleted = FALSE
   AND (r.status = 2 OR r.received_on IS NOT NULL)
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'receipt', 'migration_receipt_trail'
  FROM prj_project p
  JOIN biz_trail_record b ON b.project_code = p.code
 WHERE p.deleted = FALSE
   AND b.doc_type = 'receipt'
   AND b.project_code <> ''
ON CONFLICT (project_id, lock_type) DO NOTHING;
