-- =====================================================================
-- V233__base_task_qty_settle.sql — 薪酬项目模型 D0 刀「任务域量结」:
--   * 任务粒度重构 (共识 5): 任务 = 项目 + 基地 + 一条计价配置, 唯一键
--     project×base×unit。方案表 base_task_unit 退役: 计价组合 (data_type/unit/stage)
--     与保底量上提任务本体字段; 一任务多方案行 → 拆成多任务 (one row per unit),
--     成员关系/日报归属/月结锁定跟着搬。超量单价不搬 (单价归薪酬域 D 刀 config,
--     薪酬不读任务域任何金额/单价/保底数据), 固定绩效日额退役 (固定绩效 = 薪酬域
--     kind 1 + prjFixed 按项目带出, 任务域不算钱)。方案版本表 base_task_plan_log
--     随方案退役 (历史口径=当天生效规则算的钱口径随之消亡), 不留双轨。
--   * 日报简化单量 (共识 5): 日报按任务各报一条、一任务一单位, 行只记单量
--     (items JSONB → qty 列); 第一组合原行原位换 qty, 其余组合拆插到克隆任务,
--     拆不中的组合 = 方案变更期已删单位的历史死量 (旧口径同样不计酬) 随列退役。
--   * 月结去金额化 (共识 7): 「点结」保留 = 当月量定稿 (薪酬闸依据), 点结后该月
--     日报禁改 (校验闸不变); 结算明细金额列退役 (attend/no_att/fixed_amount/
--     over_items), 换 over_qty = 当月 Σ max(0, 当日量 − 保底量) (按人冻结)。
--   * 量结行为留痕 (共识 12): 新 base_task_settle_log (append-only, AppendOnly
--     三列), 每次点结/重结落一行人×任务×单位×当月超量值全量快照。
--   搬迁规则 (幂等可重放, Flyway 单事务; 各步带 CHECK 守卫, 空库 = 全程 no-op):
--     ① 第一 unit 行 (min id) 上提原任务行; ② 其余 unit 行克隆新任务行
--     (标题缀「·组合词面」, 同项目/基地/负责人/状态); ③ 成员克隆到拆分任务;
--     ④ 日报 items 按组合拆: 第一组合原行原位换 qty, 其余拆插克隆任务 (同键求和兜重);
--     ⑤ 月结主表克隆到拆分任务 (同 ym/点结人/时刻); ⑥ 老结算明细 over_items
--     按组合抽取 over_qty 落列, 克隆结算补拆分任务的明细行; ⑦ 建新唯一索引
--     uk_base_task_combo 替换 uk_base_task_pair, 方案两表 DROP。
--   * D 刀消费接口形态 (人×月×项目×单位×超量值): 定稿标记 = base_task_settle
--     (task_id, ym); 量事实 = base_task_settle_row (settle_id → settle.task_id →
--     base_task.project_id + data_type/unit/stage) × emp_id × over_qty。
--     本域不设投影端点, D 刀自建 RefMapper 单表/只读 join 取数。
-- =====================================================================

-- ---------- 1. base_task 加计价列 (nullable 先加, 上提后收 NOT NULL) ----------
ALTER TABLE base_task
    ADD COLUMN data_type VARCHAR(100),
    ADD COLUMN unit      VARCHAR(50),
    ADD COLUMN stage     VARCHAR(100),
    ADD COLUMN floor_qty NUMERIC(14,2);
COMMENT ON COLUMN base_task.data_type IS '计价组合·数据类型 (同 prj_pricing.data_type; 三键均可空, COALESCE 逐键相等为唯一键段)';
COMMENT ON COLUMN base_task.unit IS '计价组合·单位 (同 prj_pricing.unit)';
COMMENT ON COLUMN base_task.stage IS '计价组合·项目环节 (同 prj_pricing.stage, 可空)';
COMMENT ON COLUMN base_task.floor_qty IS '单日每人保底量 (0 = 无保底, 实际量全按超额计)';

-- ---------- 1b. 先卸旧约束再克隆 ----------
--   uk_base_task_pair = 活行 (project_id, base_id) 唯一: 克隆插入 (第 3 步) 就是往同
--   project×base 插第二个活行, 必须先卸旧约束; 新键 uk_base_task_combo 在第 9 步建。
--   (2026-11-11 槽 4 实测: 克隆先行撞 uk_base_task_pair —— 临时库无多组合任务漏测此形态)
DROP INDEX IF EXISTS uk_base_task_pair;

-- ---------- 2. 第一 unit 行上提原任务 (guard: floor_qty IS NULL = 未上提) ----------
UPDATE base_task t
   SET data_type = u.data_type, unit = u.unit, stage = u.stage, floor_qty = u.floor_qty
  FROM base_task_unit u
 WHERE u.task_id = t.id
   AND u.deleted = FALSE
   AND t.floor_qty IS NULL
   AND u.id = (SELECT min(u2.id) FROM base_task_unit u2
               WHERE u2.task_id = t.id AND u2.deleted = FALSE);

-- ---------- 3. 其余 unit 行克隆新任务 (标题缀组合词面; guard: 同组合任务不存在) ----------
INSERT INTO base_task (project_id, base_id, title, status, leader_emp_id, leader_name, remark,
    data_type, unit, stage, floor_qty, created_by, created_at, updated_by, updated_at, deleted)
SELECT t.project_id, t.base_id,
       t.title || CASE WHEN wt.combo IS NOT NULL AND wt.combo <> '' THEN '·' || wt.combo ELSE '' END,
       t.status, t.leader_emp_id, t.leader_name, t.remark,
       u.data_type, u.unit, u.stage, u.floor_qty,
       t.created_by, t.created_at, t.updated_by, t.updated_at, FALSE
  FROM base_task_unit u
  JOIN base_task t ON u.task_id = t.id AND t.deleted = FALSE
  CROSS JOIN LATERAL (
      SELECT concat_ws('/', NULLIF(u.data_type, ''), NULLIF(u.unit, ''), NULLIF(u.stage, '')) AS combo
  ) wt
 WHERE u.deleted = FALSE
   AND u.id > (SELECT min(u2.id) FROM base_task_unit u2
               WHERE u2.task_id = u.task_id AND u2.deleted = FALSE)
   AND NOT EXISTS (
       SELECT 1 FROM base_task t2
        WHERE t2.project_id = t.project_id AND t2.base_id = t.base_id AND t2.deleted = FALSE
          AND COALESCE(t2.data_type, '') = COALESCE(u.data_type, '')
          AND COALESCE(t2.unit, '')    = COALESCE(u.unit, '')
          AND COALESCE(t2.stage, '')   = COALESCE(u.stage, ''));

-- ---------- 4. floor_qty 收 NOT NULL (无 unit 行的任务兜 0) ----------
UPDATE base_task SET floor_qty = 0 WHERE floor_qty IS NULL;
ALTER TABLE base_task ALTER COLUMN floor_qty SET NOT NULL;
ALTER TABLE base_task ALTER COLUMN floor_qty SET DEFAULT 0;

-- ---------- 5. 成员克隆到拆分任务 (guard: 该成员在目标任务未有行) ----------
INSERT INTO base_task_member (task_id, emp_id, emp_name, join_date, quit_date,
    created_by, created_at, updated_by, updated_at, deleted)
SELECT c.id, m.emp_id, m.emp_name, m.join_date, m.quit_date,
       m.created_by, m.created_at, m.updated_by, m.updated_at, FALSE
  FROM base_task_member m
  JOIN base_task orig ON m.task_id = orig.id AND orig.deleted = FALSE
  JOIN base_task c ON c.project_id = orig.project_id AND c.base_id = orig.base_id
       AND c.id <> orig.id AND c.deleted = FALSE
 WHERE m.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_member m2
                    WHERE m2.task_id = c.id AND m2.emp_id = m.emp_id AND m2.deleted = FALSE);

-- ---------- 6. 日报拆分: items JSONB → qty 列 ----------
--   原任务行原位 UPDATE qty (第一组合留在原任务, 不动唯一键), 其余组合拆插到克隆
--   任务新行; 拆不中的组合 = 方案变更期已删单位的历史死量 (旧口径同样不计酬),
--   随 items 列退役丢弃, deleted 行 (历史上被覆盖的重填) 不复活。
ALTER TABLE base_task_daily ADD COLUMN qty NUMERIC(14,2);
COMMENT ON COLUMN base_task_daily.qty IS '当日单量 (一任务一单位; 一人×任务×日一行, 同天重填覆盖)';

-- 6a. 其余组合 → 克隆任务新行 (guard: 目标任务该人该日未有行)
INSERT INTO base_task_daily (task_id, emp_id, emp_name, report_date, qty,
    created_by, created_at, updated_by, updated_at, deleted)
SELECT tk.id, d.emp_id, d.emp_name, d.report_date,
       sum(COALESCE((e->>'qty')::numeric, 0)),
       d.created_by, d.created_at, d.updated_by, d.updated_at, FALSE
  FROM base_task_daily d
  JOIN base_task src ON d.task_id = src.id AND src.deleted = FALSE
  JOIN base_task tk ON tk.project_id = src.project_id AND tk.base_id = src.base_id
       AND tk.id <> src.id AND tk.deleted = FALSE
  CROSS JOIN LATERAL jsonb_array_elements(d.items) e
 WHERE d.deleted = FALSE
   AND COALESCE(e->>'type', '') = COALESCE(tk.data_type, '')
   AND COALESCE(e->>'unit', '') = COALESCE(tk.unit, '')
   AND COALESCE(e->>'stage', '') = COALESCE(tk.stage, '')
   AND NOT EXISTS (SELECT 1 FROM base_task_daily d2
                    WHERE d2.task_id = tk.id AND d2.emp_id = d.emp_id
                      AND d2.report_date = d.report_date AND d2.deleted = FALSE)
 GROUP BY tk.id, d.emp_id, d.emp_name, d.report_date, d.created_by, d.created_at, d.updated_by, d.updated_at;

-- 6b. 原任务行原位取本任务组合的量 (guard: qty IS NULL = 未拆)
UPDATE base_task_daily d
   SET qty = COALESCE((SELECT sum(COALESCE((e->>'qty')::numeric, 0))
                         FROM jsonb_array_elements(d.items) e
                        WHERE COALESCE(e->>'type', '') = COALESCE(t.data_type, '')
                          AND COALESCE(e->>'unit', '') = COALESCE(t.unit, '')
                          AND COALESCE(e->>'stage', '') = COALESCE(t.stage, '')), 0)
  FROM base_task t
 WHERE d.task_id = t.id AND d.deleted = FALSE AND d.qty IS NULL;

ALTER TABLE base_task_daily ALTER COLUMN qty SET NOT NULL;
ALTER TABLE base_task_daily ALTER COLUMN qty SET DEFAULT 0;
ALTER TABLE base_task_daily DROP COLUMN items;

-- ---------- 7. 月结迁移: 明细换 over_qty + 主表克隆到拆分任务 ----------
ALTER TABLE base_task_settle_row ADD COLUMN over_qty NUMERIC(14,2);
COMMENT ON COLUMN base_task_settle_row.over_qty IS '当月超量值 = Σ max(0, 当日量 − 保底量) (点结冻结; 薪酬域 D 刀事实接口 = 本列 × 任务计价组合)';

-- 老明细 over_items JSONB 按本任务组合抽 over_qty
UPDATE base_task_settle_row r
   SET over_qty = COALESCE((
       SELECT sum(COALESCE((e->>'overQty')::numeric, 0))
         FROM jsonb_array_elements(COALESCE(r.over_items, '[]'::jsonb)) e
        WHERE COALESCE(e->>'type', '') = COALESCE(t.data_type, '')
          AND COALESCE(e->>'unit', '') = COALESCE(t.unit, '')
          AND COALESCE(e->>'stage', '') = COALESCE(t.stage, '')), 0)
  FROM base_task_settle s, base_task t
 WHERE r.settle_id = s.id AND s.deleted = FALSE AND t.id = s.task_id;

-- 点结主表克隆到拆分任务 (同月/同点结人/同时刻; guard: 目标任务该月未有结)
INSERT INTO base_task_settle (task_id, ym, settled_by, settled_name, settled_at,
    created_by, created_at, updated_by, updated_at, deleted)
SELECT c.id, s.ym, s.settled_by, s.settled_name, s.settled_at,
       s.created_by, s.created_at, s.updated_by, s.updated_at, FALSE
  FROM base_task_settle s
  JOIN base_task orig ON s.task_id = orig.id AND orig.deleted = FALSE
  JOIN base_task c ON c.project_id = orig.project_id AND c.base_id = orig.base_id
       AND c.id <> orig.id AND c.deleted = FALSE
 WHERE s.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_settle s2
                    WHERE s2.task_id = c.id AND s2.ym = s.ym AND s2.deleted = FALSE);

-- 拆分任务的结算明细 (按目标任务组合从老明细 over_items 抽量)
INSERT INTO base_task_settle_row (settle_id, emp_id, emp_name, over_qty,
    created_by, created_at, updated_by, updated_at, deleted)
SELECT s2.id, r.emp_id, r.emp_name,
       COALESCE((SELECT sum(COALESCE((e->>'overQty')::numeric, 0))
                   FROM jsonb_array_elements(COALESCE(r.over_items, '[]'::jsonb)) e
                  WHERE COALESCE(e->>'type', '') = COALESCE(c.data_type, '')
                    AND COALESCE(e->>'unit', '') = COALESCE(c.unit, '')
                    AND COALESCE(e->>'stage', '') = COALESCE(c.stage, '')), 0),
       r.created_by, r.created_at, r.updated_by, r.updated_at, FALSE
  FROM base_task_settle s
  JOIN base_task orig ON s.task_id = orig.id AND orig.deleted = FALSE
  JOIN base_task c ON c.project_id = orig.project_id AND c.base_id = orig.base_id
       AND c.id <> orig.id AND c.deleted = FALSE
  JOIN base_task_settle s2 ON s2.task_id = c.id AND s2.ym = s.ym AND s2.deleted = FALSE
  JOIN base_task_settle_row r ON r.settle_id = s.id AND r.deleted = FALSE
 WHERE s.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM base_task_settle_row r2
                    WHERE r2.settle_id = s2.id AND r2.emp_id = r.emp_id AND r2.deleted = FALSE);

ALTER TABLE base_task_settle_row ALTER COLUMN over_qty SET NOT NULL;
ALTER TABLE base_task_settle_row ALTER COLUMN over_qty SET DEFAULT 0;
ALTER TABLE base_task_settle_row
    DROP COLUMN attend_days, DROP COLUMN no_att_days,
    DROP COLUMN fixed_amount, DROP COLUMN over_items;
ALTER TABLE base_task_settle_row
    ALTER COLUMN emp_name SET NOT NULL,
    ALTER COLUMN emp_id SET NOT NULL;
ALTER TABLE base_task_settle DROP COLUMN plan_log_id;

-- ---------- 8. 量结留痕表 (append-only; AppendOnly 三列; 共识 12) ----------
CREATE TABLE base_task_settle_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by    BIGINT,
    created_at    TIMESTAMP,
    task_id       BIGINT NOT NULL,
    ym            VARCHAR(7) NOT NULL,          -- 'yyyy-MM'
    content       JSONB NOT NULL,               -- [{empId, empName, overQty}] 人×单位×当月超量值全量快照
    operator_name VARCHAR(50) NOT NULL,
    CONSTRAINT base_task_settle_log_ym_check CHECK (ym ~ '^\d{4}-\d{2}$')
);
CREATE INDEX idx_base_task_settle_log ON base_task_settle_log (task_id, ym, created_at DESC);
COMMENT ON TABLE base_task_settle_log IS '量结行为留痕 (append-only, 永不 UPDATE/DELETE): 每次点结/重结一行全量快照, 重结不覆盖';

-- ---------- 9. 任务唯一键 project×base×unit + 方案两表退役 ----------
--   (uk_base_task_pair 已在第 1b 步提前卸掉, 见其注释)
CREATE UNIQUE INDEX uk_base_task_combo
    ON base_task (project_id, base_id, COALESCE(data_type, ''), COALESCE(unit, ''), COALESCE(stage, ''))
    WHERE deleted = FALSE;
COMMENT ON INDEX uk_base_task_combo IS '任务唯一键: 项目×基地×计价组合 (COALESCE 逐键相等; 同基地不同单位 = 多任务并存)';

DROP TABLE base_task_unit;
DROP TABLE base_task_plan_log;
