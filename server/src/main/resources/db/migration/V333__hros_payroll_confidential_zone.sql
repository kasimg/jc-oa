-- =====================================================================
-- V333__hros_payroll_confidential_zone.sql — 保密区薪酬管理 (2026-12-21)
--   口径 (grilling 三轮 Q1-Q17 拍板):
--     1) 薪酬域 13 张 hros_sal_* 表全部加 zone 列 (0 管理区 / 1 保密区), 唯一键全部带 zone 重建;
--     2) 保密区规则配置起步 = 复制普通区薪资项目 + 计薪模板 (含 ID 重映射, 不含人员/单据/薪资设置);
--     3) 存量数据迁移: 镇江保密区部门子树 (含下级) 员工的旧薪酬数据整体归入 zone=1 (金额/状态不动,
--        项目/模板/组引用重映射); 普通区其余数据逐字节不动; 旧操作记录留区 0;
--     4) 权限点播种: 新菜单/页面/查看点 + 15 页签点 + 9 写点, 默认只授 hr 角色 (sys_menu +
--        sys_role_menu + sys_field_data hr 载体 points 三轨双写, 幂等只增)。
--   已知风险 (用户确认接受): 社保公积金台账 hros_soc_record 照常回写不隔离; 发放审批沿用普通 103 流程。
-- =====================================================================

-- ---------- 1. 13 表加 zone 列 (默认 0 管理区) ----------
ALTER TABLE hros_sal_item ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_template ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_group ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_group_month ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_monthly ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_payslip ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_archive ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_settlement ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_pay_batch ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_slip_batch ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_slip_row ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_monthly_edit_log ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));
ALTER TABLE hros_sal_op_log ADD COLUMN zone SMALLINT NOT NULL DEFAULT 0 CHECK (zone IN (0, 1));

COMMENT ON COLUMN hros_sal_item.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_template.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_group.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_group_month.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_monthly.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_payslip.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_archive.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_settlement.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_pay_batch.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_slip_batch.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_slip_row.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_monthly_edit_log.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';
COMMENT ON COLUMN hros_sal_op_log.zone IS '薪酬区 (V333: 0 管理区 / 1 保密区)';

-- ---------- 2. 唯一键带 zone 重建 (两区各自唯一空间) ----------
DROP INDEX IF EXISTS uk_hros_sal_item_name;
CREATE UNIQUE INDEX uk_hros_sal_item_name ON hros_sal_item (zone, name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_template_name;
CREATE UNIQUE INDEX uk_hros_sal_template_name ON hros_sal_template (zone, name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_group_att;
CREATE UNIQUE INDEX uk_hros_sal_group_att ON hros_sal_group (att_group_id, zone) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_monthly_emp_period;
CREATE UNIQUE INDEX uk_hros_sal_monthly_emp_period
    ON hros_sal_monthly (zone, employee_id, stat_year, stat_month) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_payslip_emp_period;
CREATE UNIQUE INDEX uk_hros_sal_payslip_emp_period
    ON hros_sal_payslip (zone, employee_id, stat_year, stat_month) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_settlement_emp;
CREATE UNIQUE INDEX uk_hros_sal_settlement_emp ON hros_sal_settlement (zone, employee_id) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_pay_batch_name;
CREATE UNIQUE INDEX uk_hros_sal_pay_batch_name ON hros_sal_pay_batch (zone, name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_slip_batch_name;
CREATE UNIQUE INDEX uk_hros_sal_slip_batch_name ON hros_sal_slip_batch (zone, name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_slip_row;
CREATE UNIQUE INDEX uk_hros_sal_slip_row ON hros_sal_slip_row (zone, batch_id, employee_id) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_group_month;
CREATE UNIQUE INDEX uk_hros_sal_group_month
    ON hros_sal_group_month (zone, group_id, stat_year, stat_month) WHERE deleted = FALSE;

-- ---------- 3. 临时映射/判定表 (本迁移会话内) ----------
CREATE TEMP TABLE _v333_item_map (old_id BIGINT PRIMARY KEY, new_id BIGINT NOT NULL);
CREATE TEMP TABLE _v333_tpl_map (old_id BIGINT PRIMARY KEY, new_id BIGINT NOT NULL);
CREATE TEMP TABLE _v333_group_map (old_id BIGINT PRIMARY KEY, new_id BIGINT NOT NULL);
CREATE TEMP TABLE _v333_conf_dept (dept_id BIGINT PRIMARY KEY);
CREATE TEMP TABLE _v333_conf_emp (employee_id BIGINT PRIMARY KEY);

INSERT INTO _v333_conf_dept
WITH RECURSIVE tree AS (
    SELECT id FROM hros_department WHERE deleted = FALSE AND name = '镇江保密区'
    UNION ALL
    SELECT d.id FROM hros_department d JOIN tree t ON d.parent_id = t.id WHERE d.deleted = FALSE
)
SELECT id FROM tree;

INSERT INTO _v333_conf_emp
SELECT e.id FROM hros_employee e
WHERE e.department_id IN (SELECT dept_id FROM _v333_conf_dept);

-- JSONB 引用重映射纯函数 (item_values [{itemId,...}] → 新 id; 保持原 JSON 标量类型)
CREATE OR REPLACE FUNCTION pg_temp.v333_remap_item_values(v JSONB) RETURNS JSONB
LANGUAGE plpgsql AS $$
DECLARE
    e JSONB;
    out JSONB := '[]'::jsonb;
    v_old BIGINT;
    v_new BIGINT;
    v_val JSONB;
BEGIN
    IF v IS NULL OR jsonb_typeof(v) <> 'array' THEN
        RETURN v;
    END IF;
    FOR e IN SELECT x FROM jsonb_array_elements(v) x LOOP
        v_old := NULLIF(e->>'itemId', '')::BIGINT;
        SELECT m.new_id INTO v_new FROM _v333_item_map m WHERE m.old_id = v_old;
        IF v_new IS NOT NULL THEN
            IF jsonb_typeof(e->'itemId') = 'string' THEN
                v_val := to_jsonb(v_new::TEXT);
            ELSE
                v_val := to_jsonb(v_new);
            END IF;
            e := jsonb_set(e, '{itemId}', v_val, TRUE);
        END IF;
        out := out || jsonb_build_array(e);
    END LOOP;
    RETURN out;
END $$;

-- 模板 item_ids 字符串数组重映射
CREATE OR REPLACE FUNCTION pg_temp.v333_remap_item_ids(v JSONB) RETURNS JSONB
LANGUAGE plpgsql AS $$
DECLARE
    e JSONB;
    out JSONB := '[]'::jsonb;
    v_new BIGINT;
BEGIN
    IF v IS NULL OR jsonb_typeof(v) <> 'array' THEN
        RETURN v;
    END IF;
    FOR e IN SELECT x FROM jsonb_array_elements(v) x LOOP
        SELECT m.new_id INTO v_new FROM _v333_item_map m WHERE m.old_id = (e #>> '{}')::BIGINT;
        IF v_new IS NOT NULL THEN
            out := out || jsonb_build_array(to_jsonb(v_new::TEXT));
        ELSE
            out := out || jsonb_build_array(e);
        END IF;
    END LOOP;
    RETURN out;
END $$;

-- ---------- 4. 复制规则配置到保密区 (items + templates, ID 重映射) ----------
DO $$
DECLARE
    r RECORD;
    v_new BIGINT;
BEGIN
    FOR r IN SELECT * FROM hros_sal_item WHERE zone = 0 ORDER BY id LOOP
        INSERT INTO hros_sal_item
            (name, category, is_system, include_gross, taxable, include_net, include_cost,
             sort_order, enabled, default_amount, value_kind, fixed_value_mode, calc_config,
             created_by, updated_by, deleted, zone, created_at, updated_at)
        VALUES
            (r.name, r.category, r.is_system, r.include_gross, r.taxable, r.include_net, r.include_cost,
             r.sort_order, r.enabled, r.default_amount, r.value_kind, r.fixed_value_mode, r.calc_config,
             r.created_by, r.updated_by, r.deleted, 1, now(), now())
        RETURNING id INTO v_new;
        INSERT INTO _v333_item_map (old_id, new_id) VALUES (r.id, v_new);
    END LOOP;

    FOR r IN SELECT * FROM hros_sal_template WHERE zone = 0 ORDER BY id LOOP
        INSERT INTO hros_sal_template
            (name, item_ids, created_by, updated_by, deleted, zone, created_at, updated_at)
        VALUES
            (r.name, pg_temp.v333_remap_item_ids(r.item_ids), r.created_by, r.updated_by,
             r.deleted, 1, now(), now())
        RETURNING id INTO v_new;
        INSERT INTO _v333_tpl_map (old_id, new_id) VALUES (r.id, v_new);
    END LOOP;
END $$;

-- ---------- 5. 薪资配置组：存量按月归属/成员部门判区搬入或复制 ----------
DO $$
DECLARE
    g RECORD;
    v_conf_monthlies INT;
    v_nonconf_monthlies INT;
    v_mem_total INT;
    v_mem_conf INT;
    v_new BIGINT;
    v_tpl BIGINT;
BEGIN
    FOR g IN SELECT * FROM hros_sal_group WHERE deleted = FALSE AND zone = 0 ORDER BY id LOOP
        SELECT COUNT(*) FILTER (WHERE m.employee_id IN (SELECT employee_id FROM _v333_conf_emp)),
               COUNT(*) FILTER (WHERE m.employee_id NOT IN (SELECT employee_id FROM _v333_conf_emp))
          INTO v_conf_monthlies, v_nonconf_monthlies
          FROM hros_sal_monthly m
         WHERE m.deleted = FALSE AND m.zone = 0 AND m.group_id = g.id;

        SELECT COUNT(*),
               COUNT(*) FILTER (WHERE e.department_id IN (SELECT dept_id FROM _v333_conf_dept))
          INTO v_mem_total, v_mem_conf
          FROM hros_att_group_member am
          JOIN hros_att_group ag ON ag.id = am.group_id AND ag.deleted = FALSE
          JOIN hros_employee e ON e.id = am.employee_id
         WHERE am.group_id = g.att_group_id AND am.deleted = FALSE;

        SELECT m.new_id INTO v_tpl FROM _v333_tpl_map m WHERE m.old_id = g.template_id;

        IF (v_conf_monthlies > 0 AND v_nonconf_monthlies = 0)
           OR (v_conf_monthlies = 0 AND v_nonconf_monthlies = 0 AND v_mem_total > 0 AND v_mem_conf = v_mem_total) THEN
            -- 整组归保密区: 行本体改区 (id 不变, 历史引用无需重映射)
            UPDATE hros_sal_group
               SET zone = 1, template_id = COALESCE(v_tpl, template_id)
             WHERE id = g.id;
            INSERT INTO _v333_group_map (old_id, new_id) VALUES (g.id, g.id) ON CONFLICT DO NOTHING;
            UPDATE hros_sal_group_month SET zone = 1 WHERE group_id = g.id AND zone = 0;
        ELSIF v_conf_monthlies > 0 AND v_nonconf_monthlies > 0 THEN
            -- 混合组历史: 保密区复制一份配置行, 历史保密区月度单改挂副本
            INSERT INTO hros_sal_group
                (att_group_id, pay_day, period_start_day, period_end_day, template_id,
                 custom_days, formal_adjust_mode, tax_method, created_by, updated_by, deleted,
                 zone, created_at, updated_at)
            VALUES
                (g.att_group_id, g.pay_day, g.period_start_day, g.period_end_day,
                 COALESCE(v_tpl, g.template_id), g.custom_days, g.formal_adjust_mode,
                 g.tax_method, g.created_by, g.updated_by, g.deleted, 1, now(), now())
            RETURNING id INTO v_new;
            INSERT INTO _v333_group_map (old_id, new_id) VALUES (g.id, v_new) ON CONFLICT DO NOTHING;
            INSERT INTO hros_sal_group_month
                (group_id, stat_year, stat_month, last_calc_at, created_by, updated_by, deleted,
                 zone, created_at, updated_at)
            SELECT v_new, gm.stat_year, gm.stat_month, gm.last_calc_at, gm.created_by,
                   gm.updated_by, gm.deleted, 1, gm.created_at, gm.updated_at
              FROM hros_sal_group_month gm
             WHERE gm.group_id = g.id AND gm.zone = 0 AND gm.deleted = FALSE
            ON CONFLICT DO NOTHING;
        END IF;
    END LOOP;
END $$;

-- items 计算配置引用 (item / group id) 重映射到保密区副本 (含 groupRates)
DO $$
DECLARE
    r RECORD;
    v_cfg JSONB;
    v_new_arr JSONB;
    v_new BIGINT;
    v_key TEXT;
    v_gr JSONB;
BEGIN
    FOR r IN SELECT id, calc_config FROM hros_sal_item WHERE zone = 1 LOOP
        v_cfg := r.calc_config;
        IF v_cfg IS NULL OR jsonb_typeof(v_cfg) <> 'object' THEN
            CONTINUE;
        END IF;
        FOREACH v_key IN ARRAY ARRAY['dayWageBaseItemIds', 'statSourceItemIds'] LOOP
            IF v_cfg ? v_key AND jsonb_typeof(v_cfg -> v_key) = 'array' THEN
                SELECT COALESCE(jsonb_agg(COALESCE(to_jsonb(m.new_id), x.val) ORDER BY x.ord), '[]'::jsonb)
                  INTO v_new_arr
                  FROM jsonb_array_elements(v_cfg -> v_key) WITH ORDINALITY AS x(val, ord)
                  LEFT JOIN _v333_item_map m ON m.old_id = NULLIF(x.val #>> '{}', '')::BIGINT;
                v_cfg := jsonb_set(v_cfg, ARRAY[v_key], v_new_arr, FALSE);
            END IF;
        END LOOP;
        FOREACH v_key IN ARRAY ARRAY['fullAttendanceItemId', 'rateBaseItemId', 'hourWageBaseItemId'] LOOP
            IF v_cfg ? v_key AND v_cfg -> v_key IS NOT NULL
               AND jsonb_typeof(v_cfg -> v_key) <> 'null' THEN
                SELECT m.new_id INTO v_new FROM _v333_item_map m
                 WHERE m.old_id = NULLIF(v_cfg ->> v_key, '')::BIGINT;
                IF v_new IS NOT NULL THEN
                    v_cfg := jsonb_set(v_cfg, ARRAY[v_key], to_jsonb(v_new), FALSE);
                END IF;
            END IF;
        END LOOP;
        IF v_cfg ? 'groupRates' AND jsonb_typeof(v_cfg -> 'groupRates') = 'array' THEN
            SELECT COALESCE(jsonb_agg(x.val2 ORDER BY x.ord), '[]'::jsonb)
              INTO v_new_arr
              FROM (
                SELECT x.ord,
                       CASE WHEN g.new_id IS NOT NULL THEN
                           jsonb_set(x.val, '{groupId}',
                               CASE WHEN jsonb_typeof(x.val -> 'groupId') = 'string'
                                    THEN to_jsonb(g.new_id::TEXT) ELSE to_jsonb(g.new_id) END, TRUE)
                       ELSE x.val END AS val2
                  FROM jsonb_array_elements(v_cfg -> 'groupRates') WITH ORDINALITY AS x(val, ord)
                  LEFT JOIN _v333_group_map g ON g.old_id = NULLIF(x.val ->> 'groupId', '')::BIGINT
              ) x;
            v_cfg := jsonb_set(v_cfg, '{groupRates}', v_new_arr, FALSE);
        END IF;
        UPDATE hros_sal_item SET calc_config = v_cfg WHERE id = r.id;
    END LOOP;
END $$;

-- ---------- 6. 存量员工数据迁移到 zone=1 (金额/状态不动, 引用重映射) ----------
UPDATE hros_sal_archive a
   SET zone = 1,
       template_id = COALESCE((SELECT m.new_id FROM _v333_tpl_map m WHERE m.old_id = a.template_id), a.template_id),
       item_values = pg_temp.v333_remap_item_values(a.item_values)
 WHERE a.zone = 0 AND a.employee_id IN (SELECT employee_id FROM _v333_conf_emp);

UPDATE hros_sal_monthly m
   SET zone = 1,
       group_id = COALESCE((SELECT g.new_id FROM _v333_group_map g WHERE g.old_id = m.group_id), m.group_id),
       template_id = COALESCE((SELECT t.new_id FROM _v333_tpl_map t WHERE t.old_id = m.template_id), m.template_id),
       item_values = pg_temp.v333_remap_item_values(m.item_values)
 WHERE m.zone = 0 AND m.employee_id IN (SELECT employee_id FROM _v333_conf_emp);

UPDATE hros_sal_payslip p
   SET zone = 1,
       group_id = COALESCE((SELECT g.new_id FROM _v333_group_map g WHERE g.old_id = p.group_id), p.group_id),
       template_id = COALESCE((SELECT t.new_id FROM _v333_tpl_map t WHERE t.old_id = p.template_id), p.template_id),
       item_values = pg_temp.v333_remap_item_values(p.item_values)
 WHERE p.zone = 0 AND p.employee_id IN (SELECT employee_id FROM _v333_conf_emp);

UPDATE hros_sal_slip_row r
   SET zone = 1,
       group_id = COALESCE((SELECT g.new_id FROM _v333_group_map g WHERE g.old_id = r.group_id), r.group_id),
       template_id = COALESCE((SELECT t.new_id FROM _v333_tpl_map t WHERE t.old_id = r.template_id), r.template_id),
       item_values = pg_temp.v333_remap_item_values(r.item_values)
 WHERE r.zone = 0 AND r.employee_id IN (SELECT employee_id FROM _v333_conf_emp);

UPDATE hros_sal_settlement s
   SET zone = 1
 WHERE s.zone = 0 AND s.employee_id IN (SELECT employee_id FROM _v333_conf_emp);

INSERT INTO hros_sal_monthly_edit_log (
    monthly_id, employee_id, item_id, item_name, value_kind,
    old_amount, new_amount, source, reason, operator_name,
    created_by, created_at, zone
)
SELECT l.monthly_id, l.employee_id,
       COALESCE((SELECT m.new_id FROM _v333_item_map m WHERE m.old_id = l.item_id), l.item_id),
       l.item_name, l.value_kind, l.old_amount, l.new_amount, l.source, l.reason,
       l.operator_name, l.created_by, l.created_at, 1
 FROM hros_sal_monthly_edit_log l
 WHERE l.zone = 0 AND l.employee_id IN (SELECT employee_id FROM _v333_conf_emp);

-- 发放批: 子行全保密区 → 批改区; 混合批 → 保密区复制批行并改挂保密区子行
DO $$
DECLARE
    b RECORD;
    v_total INT;
    v_moved INT;
    v_new BIGINT;
    v_tpl BIGINT;
BEGIN
    FOR b IN SELECT * FROM hros_sal_pay_batch WHERE deleted = FALSE AND zone = 0 ORDER BY id LOOP
        SELECT COUNT(*), COUNT(*) FILTER (WHERE zone = 1)
          INTO v_total, v_moved
          FROM hros_sal_payslip WHERE batch_id = b.id AND deleted = FALSE;
        IF v_moved > 0 THEN
            SELECT m.new_id INTO v_tpl FROM _v333_tpl_map m WHERE m.old_id = b.template_id;
            IF v_moved = v_total THEN
                UPDATE hros_sal_pay_batch
                   SET zone = 1, template_id = COALESCE(v_tpl, template_id)
                 WHERE id = b.id;
            ELSE
                INSERT INTO hros_sal_pay_batch
                    (name, stat_year, stat_month, template_id, status, pay_date, remark,
                     created_by, updated_by, deleted, zone, created_at, updated_at)
                VALUES
                    (b.name, b.stat_year, b.stat_month, COALESCE(v_tpl, b.template_id), b.status,
                     b.pay_date, b.remark, b.created_by, b.updated_by, b.deleted, 1,
                     b.created_at, b.updated_at)
                RETURNING id INTO v_new;
                UPDATE hros_sal_payslip SET batch_id = v_new WHERE batch_id = b.id AND zone = 1;
            END IF;
        END IF;
    END LOOP;
END $$;

-- 工资条批: 子行全保密区 → 批改区; 混合批 → 保密区复制批行并改挂保密区子行
DO $$
DECLARE
    b RECORD;
    v_total INT;
    v_moved INT;
    v_new BIGINT;
BEGIN
    FOR b IN SELECT * FROM hros_sal_slip_batch WHERE deleted = FALSE AND zone = 0 ORDER BY id LOOP
        SELECT COUNT(*), COUNT(*) FILTER (WHERE zone = 1)
          INTO v_total, v_moved
          FROM hros_sal_slip_row WHERE batch_id = b.id AND deleted = FALSE;
        IF v_moved > 0 THEN
            IF v_moved = v_total THEN
                UPDATE hros_sal_slip_batch SET zone = 1 WHERE id = b.id;
            ELSE
                INSERT INTO hros_sal_slip_batch
                    (name, stat_year, stat_month, status, sent_at, slip_count, remark,
                     created_by, updated_by, deleted, zone, created_at, updated_at)
                VALUES
                    (b.name, b.stat_year, b.stat_month, b.status, b.sent_at, v_moved, b.remark,
                     b.created_by, b.updated_by, b.deleted, 1, b.created_at, b.updated_at)
                RETURNING id INTO v_new;
                UPDATE hros_sal_slip_row SET batch_id = v_new WHERE batch_id = b.id AND zone = 1;
            END IF;
        END IF;
    END LOOP;
END $$;

-- ---------- 7. 权限点播种 (sys_menu + sys_role_menu + hr 载体 points 三轨双写, 幂等只增) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(MAX(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.parent_id, '保密区薪酬管理', 1, 'payroll-confidential', 'M19C', 'menu:payroll-confidential',
       'lock', COALESCE(p.order_num, 100) + 1, 0, 0
  FROM sys_menu p
 WHERE p.perms = 'menu:payroll'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:payroll-confidential');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '保密区薪酬管理', 1, NULL, NULL, 'page:payroll-confidential', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:payroll-confidential'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:payroll-confidential');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬查看', 2, 'act:payrollConf.view', 5 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.view');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资配置', 2, 'act:payrollConf.nav.config', 200 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：计薪与发放', 2, 'act:payrollConf.nav.monthly', 201 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：电子工资条', 2, 'act:payrollConf.nav.slip', 202 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：报表分析', 2, 'act:payrollConf.nav.report', 203 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.report');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：操作记录', 2, 'act:payrollConf.nav.oplog', 204 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.oplog');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资项目', 2, 'act:payrollConf.nav.config.items', 205 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.items');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：计薪模板', 2, 'act:payrollConf.nav.config.templates', 206 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.templates');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资设置', 2, 'act:payrollConf.nav.config.settings', 207 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.settings');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：薪资档案', 2, 'act:payrollConf.nav.config.archives', 208 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.config.archives');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：月度计薪单', 2, 'act:payrollConf.nav.monthly.monthly', 210 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly.monthly');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：工资发放', 2, 'act:payrollConf.nav.monthly.pay', 211 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly.pay');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：离职结算', 2, 'act:payrollConf.nav.monthly.settlements', 212 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.monthly.settlements');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：发放记录', 2, 'act:payrollConf.nav.slip.batches', 213 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip.batches');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：反馈记录', 2, 'act:payrollConf.nav.slip.feedbacks', 214 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip.feedbacks');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬页签：发放统计', 2, 'act:payrollConf.nav.slip.stats', 215 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:payrollConf.nav.slip.stats');

-- 9 个保密区写点 (真正写端点 @RequiresPoint 消费; 与普通 payroll.* 各自独立)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬归档', 2, 'payrollConf.archive.edit', 10 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.archive.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪资设置', 2, 'payrollConf.group.edit', 30 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.group.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬项目', 2, 'payrollConf.item.edit', 40 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.item.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区月度薪资', 2, 'payrollConf.monthly.edit', 70 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.monthly.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区工资发放批', 2, 'payrollConf.pay.edit', 80 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.pay.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬报表导出', 2, 'payrollConf.report.export', 90 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.report.export');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区薪酬结算单', 2, 'payrollConf.settlement.edit', 120 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.settlement.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区工资条批次', 2, 'payrollConf.slip.edit', 130 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.slip.edit');
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '保密区计薪模板', 2, 'payrollConf.template.edit', 160 FROM sys_menu p
 WHERE p.perms = 'page:payroll-confidential' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payrollConf.template.edit');

-- 默认只授 hr 角色 (管理员走通配; 其他角色不授)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms IN (
       'menu:payroll-confidential', 'page:payroll-confidential', 'act:payrollConf.view',
       'act:payrollConf.nav.config', 'act:payrollConf.nav.monthly', 'act:payrollConf.nav.slip',
       'act:payrollConf.nav.report', 'act:payrollConf.nav.oplog',
       'act:payrollConf.nav.config.items', 'act:payrollConf.nav.config.templates',
       'act:payrollConf.nav.config.settings', 'act:payrollConf.nav.config.archives',
       'act:payrollConf.nav.monthly.monthly', 'act:payrollConf.nav.monthly.pay',
       'act:payrollConf.nav.monthly.settlements',
       'act:payrollConf.nav.slip.batches', 'act:payrollConf.nav.slip.feedbacks',
       'act:payrollConf.nav.slip.stats',
       'payrollConf.archive.edit', 'payrollConf.group.edit', 'payrollConf.item.edit',
       'payrollConf.monthly.edit', 'payrollConf.pay.edit', 'payrollConf.report.export',
       'payrollConf.settlement.edit', 'payrollConf.slip.edit', 'payrollConf.template.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- hr 载体 points 追加 (act: 形进 /me can; 写点 bare 形照 V235 双写纪律)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         COALESCE(data -> 'points', '[]'::jsonb)
         || COALESCE((
              SELECT jsonb_agg(to_jsonb(x.v))
                FROM unnest(ARRAY[
                    'menu:payroll-confidential', 'page:payroll-confidential', 'act:payrollConf.view',
                    'act:payrollConf.nav.config', 'act:payrollConf.nav.monthly', 'act:payrollConf.nav.slip',
                    'act:payrollConf.nav.report', 'act:payrollConf.nav.oplog',
                    'act:payrollConf.nav.config.items', 'act:payrollConf.nav.config.templates',
                    'act:payrollConf.nav.config.settings', 'act:payrollConf.nav.config.archives',
                    'act:payrollConf.nav.monthly.monthly', 'act:payrollConf.nav.monthly.pay',
                    'act:payrollConf.nav.monthly.settlements',
                    'act:payrollConf.nav.slip.batches', 'act:payrollConf.nav.slip.feedbacks',
                    'act:payrollConf.nav.slip.stats',
                    'payrollConf.archive.edit', 'payrollConf.group.edit', 'payrollConf.item.edit',
                    'payrollConf.monthly.edit', 'payrollConf.pay.edit', 'payrollConf.report.export',
                    'payrollConf.settlement.edit', 'payrollConf.slip.edit', 'payrollConf.template.edit',
                    'act:payrollConf.archive.edit', 'act:payrollConf.group.edit', 'act:payrollConf.item.edit',
                    'act:payrollConf.monthly.edit', 'act:payrollConf.pay.edit', 'act:payrollConf.report.export',
                    'act:payrollConf.settlement.edit', 'act:payrollConf.slip.edit', 'act:payrollConf.template.edit'
                ]) AS x(v)
               WHERE NOT COALESCE(data -> 'points', '[]'::jsonb) @> jsonb_build_array(to_jsonb(x.v))
            ), '[]'::jsonb),
         TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data -> 'points' IS NOT NULL
   AND jsonb_typeof(data -> 'points') = 'array';

DROP TABLE IF EXISTS _v333_conf_emp;
DROP TABLE IF EXISTS _v333_conf_dept;
DROP TABLE IF EXISTS _v333_group_map;
DROP TABLE IF EXISTS _v333_tpl_map;
DROP TABLE IF EXISTS _v333_item_map;