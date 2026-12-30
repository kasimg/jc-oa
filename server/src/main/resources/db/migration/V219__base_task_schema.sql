-- =====================================================================
-- V219__base_task_schema.sql — 基地开支统计域 (基地 / 基地任务 / 方案 / 成员 / 日报 / 月结)
--   * 需求契约: docs/任务计划-基地开支统计-2026-11-05.md (grilling 三轮 16 问拍板)。
--   * 基地 = 组织树边界节点 (category 5/6/7) 的一一对应档案 (partial unique 兜死);
--     项目×基地 = 任务唯一; 任务带薪酬方案 (固定绩效日额 + 单位行: 日保底量/超量单价);
--     参数变更全量快照进 base_task_plan_log (append-only, 日报日按当天生效版本算, 不追溯);
--     日报人×日一行 (items JSONB 同 prj 组合键); 月结落表锁定, 已结月日报禁改。
--   * 计酬口径: 超额 = 逐日 max(0, 实际量 − 当日保底) × 当日单价 (按单位分开);
--     固定绩效月额 = 日额 × 实际出勤天 (hros_att_daily.status ∈ 1/2/3 ∩ 在册区间)。
--   * 权限: menu:base/page:base 载体 = 全部非供应商角色 (照 V189 task 先例, 行级走数据域);
--     act:base.edit / act:basetask.manage / act:basetask.member 默认只授 admin (权限页发放)。
-- =====================================================================

-- ---------- 1. 基地档案 ----------
CREATE TABLE base_info (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by  BIGINT,
    created_at  TIMESTAMP,
    updated_by  BIGINT,
    updated_at  TIMESTAMP,
    deleted     BOOLEAN NOT NULL DEFAULT FALSE,
    dept_id     BIGINT NOT NULL,                 -- 组织树边界节点 (category 5/6/7)
    code        VARCHAR(50) NOT NULL,            -- 基地编码
    status      SMALLINT NOT NULL DEFAULT 1,     -- 1 启用 / 2 停用
    remark      VARCHAR(500)
);
CREATE UNIQUE INDEX uk_base_info_dept ON base_info (dept_id) WHERE deleted = FALSE;
CREATE UNIQUE INDEX uk_base_info_code ON base_info (code) WHERE deleted = FALSE;
COMMENT ON TABLE base_info IS '基地档案: 与组织树边界节点 (分公司/子公司/分支机构) 一一对应';

-- ---------- 2. 基地任务 ----------
CREATE TABLE base_task (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by       BIGINT,
    created_at       TIMESTAMP,
    updated_by       BIGINT,
    updated_at       TIMESTAMP,
    deleted          BOOLEAN NOT NULL DEFAULT FALSE,
    project_id       BIGINT NOT NULL,
    base_id          BIGINT NOT NULL,
    title            VARCHAR(100),               -- 可空, 展示回落「项目名×基地名」
    status           SMALLINT NOT NULL DEFAULT 1, -- 1 进行中 / 2 已完成 / 3 已终止
    daily_allowance  NUMERIC(14,2) NOT NULL DEFAULT 0,  -- 固定绩效日额 (任务内全员统一)
    leader_emp_id    BIGINT,                     -- 任务负责人 (员工 id; 绑成员/方案/月结/代改日报)
    leader_name      VARCHAR(50),
    remark           VARCHAR(500),
    CONSTRAINT base_task_status_check CHECK (status IN (1, 2, 3))
);
CREATE UNIQUE INDEX uk_base_task_pair ON base_task (project_id, base_id) WHERE deleted = FALSE;
CREATE INDEX idx_base_task_base ON base_task (base_id);
COMMENT ON TABLE base_task IS '基地任务: 项目×基地唯一; 不设总量上限, 实际量以日报为准';

-- ---------- 3. 方案单位行 (当前生效) ----------
CREATE TABLE base_task_unit (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by  BIGINT,
    created_at  TIMESTAMP,
    updated_by  BIGINT,
    updated_at  TIMESTAMP,
    deleted     BOOLEAN NOT NULL DEFAULT FALSE,
    task_id     BIGINT NOT NULL,
    data_type   VARCHAR(100),                    -- 计价组合键: 类型×单位×工序 (⊆ prj_pricing self 行; 三键同源可空)
    unit        VARCHAR(50),
    stage       VARCHAR(100),
    floor_qty   NUMERIC(14,2) NOT NULL DEFAULT 0,   -- 单日每人保底量 (任务内全员一致, 无总量概念)
    over_price  NUMERIC(14,4) NOT NULL DEFAULT 0    -- 超量单价 (元/单位, 区分单位)
);
CREATE UNIQUE INDEX uk_base_task_unit_combo
    ON base_task_unit (task_id, COALESCE(data_type, ''), COALESCE(unit, ''), COALESCE(stage, ''));
    -- 三键同 prj_pricing 均可空: 表达式唯一兜「空段同组合只一行」(组合匹配 COALESCE 逐键相等)
CREATE INDEX idx_base_task_unit_task ON base_task_unit (task_id);
COMMENT ON TABLE base_task_unit IS '任务薪酬方案单位行 (当前生效); 变更历史见 base_task_plan_log';

-- ---------- 4. 方案版本留痕 (append-only; 日报日取 effective_date ≤ 当日的最新版本) ----------
CREATE TABLE base_task_plan_log (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by     BIGINT,
    created_at     TIMESTAMP,
    updated_by     BIGINT,
    updated_at     TIMESTAMP,
    deleted        BOOLEAN NOT NULL DEFAULT FALSE,
    task_id        BIGINT NOT NULL,
    effective_date DATE NOT NULL,                -- 变更日 = 生效日 (只影响之后的天)
    payload        JSONB NOT NULL,               -- 全量快照 {dailyAllowance, units:[{id,dataType,unit,stage,floorQty,overPrice}]}
    changed_name   VARCHAR(50)
);
CREATE INDEX idx_base_task_plan_task ON base_task_plan_log (task_id, effective_date);
COMMENT ON TABLE base_task_plan_log IS '方案版本留痕: 历史＝按当天生效规则算的依据; 不追溯已落数值';

-- ---------- 5. 任务成员 (区间行; 一人可同时挂多任务, 同任务一行) ----------
CREATE TABLE base_task_member (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by BIGINT,
    created_at TIMESTAMP,
    updated_by BIGINT,
    updated_at TIMESTAMP,
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    task_id    BIGINT NOT NULL,
    emp_id     BIGINT NOT NULL,
    emp_name   VARCHAR(50) NOT NULL,
    join_date  DATE NOT NULL,
    quit_date  DATE                              -- NULL = 在册; 退出后再加入 = 恢复行 (join_date 改新日)
);
CREATE UNIQUE INDEX uk_base_task_member ON base_task_member (task_id, emp_id) WHERE deleted = FALSE;
CREATE INDEX idx_base_task_member_emp ON base_task_member (emp_id);
COMMENT ON TABLE base_task_member IS '任务成员区间行: 在册 = join_date ≤ d ≤ (quit_date 或 ∞)';

-- ---------- 6. 任务日报 (人×日一行, 同天覆盖; 超额不落库, 读/结时按版本现算) ----------
CREATE TABLE base_task_daily (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by  BIGINT,
    created_at  TIMESTAMP,
    updated_by  BIGINT,
    updated_at  TIMESTAMP,
    deleted     BOOLEAN NOT NULL DEFAULT FALSE,
    task_id     BIGINT NOT NULL,
    emp_id      BIGINT NOT NULL,
    emp_name    VARCHAR(50) NOT NULL,
    report_date DATE NOT NULL,
    items       JSONB NOT NULL DEFAULT '[]'      -- [{type,unit,stage,qty}] 组合键⊆任务单位行
);
CREATE UNIQUE INDEX uk_base_task_daily ON base_task_daily (task_id, emp_id, report_date) WHERE deleted = FALSE;
CREATE INDEX idx_base_task_daily_emp ON base_task_daily (emp_id, report_date);
COMMENT ON TABLE base_task_daily IS '任务日报: 在册成员才可填, 负责人可代改; 未结月任意补填';

-- ---------- 7. 月度结算主表 (负责人手动点结, (task_id, ym) 唯一) ----------
CREATE TABLE base_task_settle (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by   BIGINT,
    created_at   TIMESTAMP,
    updated_by   BIGINT,
    updated_at   TIMESTAMP,
    deleted      BOOLEAN NOT NULL DEFAULT FALSE,
    task_id      BIGINT NOT NULL,
    ym           VARCHAR(7) NOT NULL,            -- 'yyyy-MM'
    plan_log_id  BIGINT,                         -- 点结时生效的方案版本 (留痕)
    settled_by   BIGINT,
    settled_name VARCHAR(50) NOT NULL,
    settled_at   TIMESTAMP NOT NULL,
    CONSTRAINT base_task_settle_ym_check CHECK (ym ~ '^\d{4}-\d{2}$')
);
CREATE UNIQUE INDEX uk_base_task_settle ON base_task_settle (task_id, ym) WHERE deleted = FALSE;
COMMENT ON TABLE base_task_settle IS '月度结算: 点结即锁定当月 (日报禁改); 同月重结 = 覆盖重算, 跨月不可动';

-- ---------- 8. 月度结算明细 (人×月) ----------
CREATE TABLE base_task_settle_row (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by   BIGINT,
    created_at   TIMESTAMP,
    updated_by   BIGINT,
    updated_at   TIMESTAMP,
    deleted      BOOLEAN NOT NULL DEFAULT FALSE,
    settle_id    BIGINT NOT NULL,
    emp_id       BIGINT NOT NULL,
    emp_name     VARCHAR(50) NOT NULL,
    attend_days  INT NOT NULL DEFAULT 0,         -- 实际出勤∩在册天数 (status 1/2/3)
    no_att_days  INT NOT NULL DEFAULT 0,         -- 在册∩当月但无日结行的天数 (预警展示)
    fixed_amount NUMERIC(14,2) NOT NULL DEFAULT 0,  -- 固定绩效 = 日额 × attend_days
    over_items   JSONB NOT NULL DEFAULT '[]'     -- [{type,unit,stage,overQty,overAmount}] 按单位分开
);
CREATE INDEX idx_base_task_settle_row ON base_task_settle_row (settle_id);
COMMENT ON TABLE base_task_settle_row IS '结算明细: 超额按结算时版本快照落定, 重结覆盖';

-- ---------- 9. 菜单权限树 (免 id, 挂主业务 grp:G1 id=1000, 照 V189 先例) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1000, '基地管理', 1, 'bases', 'base/index', 'menu:base', 'office-building', 120, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:base');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '基地管理页', 1, NULL, NULL, 'page:base', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:base'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:base');

-- 三动作点挂 page:base 下: 基地档案管理 / 项目侧任务管理 / 任务负责人侧
INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, v.name, 2, NULL, NULL, v.perms, NULL, 0, 1, 0
  FROM sys_menu p,
       (VALUES ('基地档案管理', 'act:base.edit'),
               ('基地任务管理', 'act:basetask.manage'),
               ('基地任务执行', 'act:basetask.member')) AS v(name, perms)
 WHERE p.perms = 'page:base'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

-- admin 若依 perms 轨追加五行 (业务角色零预授权, 权限页发放)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:base', 'page:base', 'act:base.edit', 'act:basetask.manage', 'act:basetask.member')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 10. 载体点集 (幂等; 照 V189 task 先例: 菜单键全员, 动作点默认 admin) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:base", "page:base"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:base"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["act:base.edit", "act:basetask.manage", "act:basetask.member"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["act:base.edit"]'::jsonb;
