-- =====================================================================
-- V443__project_customer_lock.sql — 项目所属客户永久锁定事实 (ADR 0014 / ticket 02)
--   * 新表 prj_customer_lock: 项目首次出现锁定事实即追记一行, 唯一 (project_id, lock_type);
--     后续删除日报 / 完成量归零不解锁 (只追加, 永不 UPDATE/DELETE).
--     类型: daily_report 项目日报 / manual_done 项目手填完成量 / base_task_done 基地任务日报完成量.
--   * 新表 prj_customer_lock_gap: 记录存量证据缺口 (不据此造锁定事实). 基地任务日报量变日志
--     (V242) 建立前的记录若当前为零且无正数日志, 无法证明从未填过正数 → 记 gap, 不补写事实.
--     项目手填完成量在 V386 历史计价台账前无逐值留痕, 仅按当前 done_manual/base_done 与
--     pricing_history 快照回收; 其余无法还原的历史不臆造.
--   * 存量回填 (幂等, 可重放): 当前行 + 可追溯历史 (prj_change_log 日报动作 / base_task_daily_log
--     新旧正数 / pricing_history 快照 doneManual|baseDone 正数).
-- =====================================================================

CREATE TABLE IF NOT EXISTS prj_customer_lock (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id BIGINT      NOT NULL,
    lock_type  VARCHAR(40) NOT NULL,
    source     VARCHAR(40) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_prj_customer_lock ON prj_customer_lock (project_id, lock_type);
CREATE INDEX IF NOT EXISTS idx_prj_customer_lock_project ON prj_customer_lock (project_id);
COMMENT ON TABLE prj_customer_lock IS '项目所属客户永久锁定事实 (ADR 0014; 只追加, 删除/归零不解锁)';
COMMENT ON COLUMN prj_customer_lock.lock_type IS '锁定事实类型: daily_report / manual_done / base_task_done';
COMMENT ON COLUMN prj_customer_lock.source IS '事实来源 (写入口/存量回填通道; 仅审计用)';

CREATE TABLE IF NOT EXISTS prj_customer_lock_gap (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id BIGINT       NOT NULL,
    gap_type   VARCHAR(40)  NOT NULL,
    detail     VARCHAR(500) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_prj_customer_lock_gap ON prj_customer_lock_gap (project_id, gap_type);
COMMENT ON TABLE prj_customer_lock_gap IS '所属客户锁定的存量证据缺口 (只记录不可还原范围, 不据此造锁定事实)';
COMMENT ON COLUMN prj_customer_lock_gap.detail IS '缺口说明 (为何无法从现有证据判断是否曾发生锁定事实)';

-- ---------- 存量回填: 项目日报 (当前行或 change_log 填写/删除日报) ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'daily_report', 'migration_daily'
  FROM prj_project p
 WHERE p.deleted = FALSE
   AND (
       EXISTS (SELECT 1 FROM daily_report d WHERE d.project_id = p.id)
       OR EXISTS (
           SELECT 1 FROM prj_change_log c
            WHERE c.project_id = p.id
              AND c.action IN ('填写日报', '删除日报')
       )
   )
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 存量回填: 项目手填完成量 (当前 done_manual/base_done 或历史台账快照) ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'manual_done', 'migration_current'
  FROM prj_project p
  JOIN prj_pricing r ON r.project_id = p.id
 WHERE p.deleted = FALSE
   AND r.deleted = FALSE
   AND r.supplier_id IS NULL
   AND (r.done_manual > 0 OR r.base_done > 0)
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'manual_done', 'migration_pricing_history'
  FROM prj_project p
  JOIN pricing_history h ON h.project_id = p.id
 WHERE p.deleted = FALSE
   AND h.deleted = FALSE
   AND h.side = 'execution'
   AND (
       COALESCE(NULLIF(h.snapshot ->> 'doneManual', '')::numeric, 0) > 0
       OR COALESCE(NULLIF(h.snapshot ->> 'baseDone', '')::numeric, 0) > 0
   )
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 存量回填: 基地任务日报完成量 (当前行或量变日志新旧值正数) ----------
INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'base_task_done', 'migration_base_current'
  FROM prj_project p
  JOIN base_task t ON t.project_id = p.id
  JOIN base_task_daily d ON d.task_id = t.id
 WHERE p.deleted = FALSE
   AND d.qty > 0
ON CONFLICT (project_id, lock_type) DO NOTHING;

INSERT INTO prj_customer_lock (project_id, lock_type, source)
SELECT DISTINCT p.id, 'base_task_done', 'migration_base_log'
  FROM prj_project p
  JOIN base_task t ON t.project_id = p.id
  JOIN base_task_daily_log l ON l.task_id = t.id
 WHERE p.deleted = FALSE
   AND (l.new_qty > 0 OR l.old_qty > 0)
ON CONFLICT (project_id, lock_type) DO NOTHING;

-- ---------- 证据缺口: 量变日志 (V242) 前留下的基地任务日报, 当前零量且无正数历史 ----------
INSERT INTO prj_customer_lock_gap (project_id, gap_type, detail)
SELECT DISTINCT p.id, 'base_task_daily_pre_log',
       '基地任务日报存在量变日志建立前的记录且当前量为零、无正数历史证据，无法还原是否曾填报正数'
  FROM prj_project p
  JOIN base_task t ON t.project_id = p.id
  JOIN base_task_daily d ON d.task_id = t.id
 WHERE p.deleted = FALSE
   AND d.qty <= 0
   AND NOT EXISTS (
       SELECT 1 FROM base_task_daily_log l
        WHERE l.task_id = d.task_id
          AND l.emp_id = d.emp_id
          AND l.report_date = d.report_date
          AND l.old_qty IS NULL
   )
   AND NOT EXISTS (
       SELECT 1 FROM prj_customer_lock f
        WHERE f.project_id = p.id
   )
ON CONFLICT (project_id, gap_type) DO NOTHING;
