-- =====================================================================
-- V446__project_customer_lock_gaps.sql — 所属客户锁定的存量证据缺口补齐 (ADR 0014)
--   V443/V445 已记 base_task_daily_pre_log / supplier_settle_pre_trail 两类项目级缺口;
--   本迁移补记 V443/V444 注释中仅以文字说明的不可还原存量类别 (只记缺口, 不造锁定事实):
--   * manual_done_pre_ledger (项目级): 2026-12-25 历史计价台账 (V386) 上线前创建的项目,
--     仍有自营计价行 (supplier_id IS NULL), 当前手填/遗留完成量均为零且无正数台账快照,
--     也无任何锁定事实. 台账前无逐值留痕, 无法证明历史上从未填过正数, 如实记缺口.
--   * reim_project_pre_structured (全库级, project_id = 0): 早期报销改关联项目只有人工自由文本
--     reim_proj_log.from_text/to_text (无项目 id 结构化列), 无法可靠归属到具体项目, 不猜测项目.
--   * finance_purged_pre_trail (全库级, project_id = 0): 早期财务记录若被物理清空且无时间线/台账,
--     无任何可定位到项目的证据, 记为全库级缺口, 不补写业务事实.
--   缺口不影响换客户判定; 重放幂等 (ON CONFLICT DO NOTHING).
--   project_id = 0 为全库级缺口的哨兵值 (不对应 prj_project 行), 仅用于透明登记范围.
-- =====================================================================

INSERT INTO prj_customer_lock_gap (project_id, gap_type, detail)
SELECT DISTINCT p.id, 'manual_done_pre_ledger',
       '项目手填完成量在历史计价台账上线前无逐值留痕，当前为零且无正数历史证据，无法还原是否曾填过正数'
  FROM prj_project p
  JOIN prj_pricing r ON r.project_id = p.id
 WHERE p.deleted = FALSE
   AND r.deleted = FALSE
   AND r.supplier_id IS NULL
   AND p.created_at < TIMESTAMPTZ '2026-12-25 00:00:00+08'
   AND COALESCE(r.done_manual, 0) <= 0
   AND COALESCE(r.base_done, 0) <= 0
   AND NOT EXISTS (
       SELECT 1 FROM pricing_history h
        WHERE h.project_id = p.id AND h.deleted = FALSE AND h.side = 'execution'
          AND (
              COALESCE(NULLIF(h.snapshot ->> 'doneManual', '')::numeric, 0) > 0
              OR COALESCE(NULLIF(h.snapshot ->> 'baseDone', '')::numeric, 0) > 0
          )
   )
   AND NOT EXISTS (SELECT 1 FROM prj_customer_lock f WHERE f.project_id = p.id)
ON CONFLICT (project_id, gap_type) DO NOTHING;

INSERT INTO prj_customer_lock_gap (project_id, gap_type, detail)
VALUES (0, 'reim_project_pre_structured',
        '早期报销改关联项目仅有人工自由文本 reim_proj_log（无项目 id 结构化列），无法可靠还原到具体项目，未据此补写锁定事实')
ON CONFLICT (project_id, gap_type) DO NOTHING;

INSERT INTO prj_customer_lock_gap (project_id, gap_type, detail)
VALUES (0, 'finance_purged_pre_trail',
        '早期财务记录被物理清空且无业务时间线/历史计价台账留痕，无证据可定位到具体项目，未据此补写锁定事实')
ON CONFLICT (project_id, gap_type) DO NOTHING;
