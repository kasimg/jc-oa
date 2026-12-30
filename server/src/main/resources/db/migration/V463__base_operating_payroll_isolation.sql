-- =====================================================================
-- V463__base_operating_payroll_isolation.sql — 基地薪酬 (zone=2, base_id) 三层隔离底座 (ticket 07)
--   口径 (ADR-0014 / 07-base-payroll-isolation-calc.md):
--     1) 薪酬域 13 张 hros_sal_* 表由二元区 (zone IN (0, 1)) 扩展为三层隔离 (zone IN (0, 1, 2)) + base_id:
--        - zone IN (0, 1) (本部管理区/保密区) 强制 base_id IS NULL;
--        - zone = 2 (基地薪酬) 强制 base_id IS NOT NULL;
--     2) 业务唯一索引全部按 (zone, COALESCE(base_id, 0), ...) 重建:
--        本部两区保持原有唯一性，各启用基地在 (2, base_id) 内完全独立隔离;
--     3) 扩 hros_sal_item.value_kind 值域加入 17「基地项目绩效」(只读引擎项，Ticket 08 接规则算薪).
-- =====================================================================

-- ---------- 1. 13 张 hros_sal_* 表扩 zone (0/1/2) 与 base_id ----------
DO $$
DECLARE
    v_tbl TEXT;
    v_con TEXT;
    v_tables TEXT[] := ARRAY[
        'hros_sal_item',
        'hros_sal_template',
        'hros_sal_group',
        'hros_sal_group_month',
        'hros_sal_monthly',
        'hros_sal_payslip',
        'hros_sal_archive',
        'hros_sal_settlement',
        'hros_sal_pay_batch',
        'hros_sal_slip_batch',
        'hros_sal_slip_row',
        'hros_sal_monthly_edit_log',
        'hros_sal_op_log'
    ];
BEGIN
    FOREACH v_tbl IN ARRAY v_tables LOOP
        FOR v_con IN
            SELECT conname
              FROM pg_constraint
             WHERE conrelid = v_tbl::regclass
               AND contype = 'c'
               AND pg_get_constraintdef(oid) ILIKE '%zone%'
        LOOP
            EXECUTE format('ALTER TABLE %I DROP CONSTRAINT IF EXISTS %I', v_tbl, v_con);
        END LOOP;

        EXECUTE format('ALTER TABLE %I ADD COLUMN IF NOT EXISTS base_id BIGINT', v_tbl);
        EXECUTE format('ALTER TABLE %I ADD CONSTRAINT %I CHECK (zone IN (0, 1, 2))',
                       v_tbl, v_tbl || '_zone_check');
        EXECUTE format(
            'ALTER TABLE %I ADD CONSTRAINT %I CHECK ((zone IN (0, 1) AND base_id IS NULL) OR (zone = 2 AND base_id IS NOT NULL))',
            v_tbl, v_tbl || '_zone_base_check');
        EXECUTE format('COMMENT ON COLUMN %I.zone IS %L',
                       v_tbl, '薪酬区 (V333/V463: 0 管理区 / 1 保密区 / 2 基地薪酬)');
        EXECUTE format('COMMENT ON COLUMN %I.base_id IS %L',
                       v_tbl, '所属基地 ID (V463: zone=2 必填, zone=0/1 恒空)');
    END LOOP;
END $$;

-- ---------- 2. 10 个部分唯一索引按 (zone, COALESCE(base_id, 0), ...) 重建 ----------
DROP INDEX IF EXISTS uk_hros_sal_item_name;
CREATE UNIQUE INDEX uk_hros_sal_item_name
    ON hros_sal_item (zone, COALESCE(base_id, 0), name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_template_name;
CREATE UNIQUE INDEX uk_hros_sal_template_name
    ON hros_sal_template (zone, COALESCE(base_id, 0), name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_group_att;
CREATE UNIQUE INDEX uk_hros_sal_group_att
    ON hros_sal_group (att_group_id, zone, COALESCE(base_id, 0)) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_group_month;
CREATE UNIQUE INDEX uk_hros_sal_group_month
    ON hros_sal_group_month (zone, COALESCE(base_id, 0), group_id, stat_year, stat_month) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_monthly_emp_period;
CREATE UNIQUE INDEX uk_hros_sal_monthly_emp_period
    ON hros_sal_monthly (zone, COALESCE(base_id, 0), employee_id, stat_year, stat_month) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_payslip_emp_period;
CREATE UNIQUE INDEX uk_hros_sal_payslip_emp_period
    ON hros_sal_payslip (zone, COALESCE(base_id, 0), employee_id, stat_year, stat_month) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_settlement_emp;
CREATE UNIQUE INDEX uk_hros_sal_settlement_emp
    ON hros_sal_settlement (zone, COALESCE(base_id, 0), employee_id) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_pay_batch_name;
CREATE UNIQUE INDEX uk_hros_sal_pay_batch_name
    ON hros_sal_pay_batch (zone, COALESCE(base_id, 0), name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_slip_batch_name;
CREATE UNIQUE INDEX uk_hros_sal_slip_batch_name
    ON hros_sal_slip_batch (zone, COALESCE(base_id, 0), name) WHERE deleted = FALSE;

DROP INDEX IF EXISTS uk_hros_sal_slip_row;
CREATE UNIQUE INDEX uk_hros_sal_slip_row
    ON hros_sal_slip_row (zone, COALESCE(base_id, 0), batch_id, employee_id) WHERE deleted = FALSE;

-- ---------- 3. 基地查询辅助索引 ----------
CREATE INDEX IF NOT EXISTS idx_hros_sal_archive_zone_base_emp
    ON hros_sal_archive (zone, base_id, employee_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_hros_sal_monthly_zone_base_period
    ON hros_sal_monthly (zone, base_id, group_id, stat_year, stat_month) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_hros_sal_op_log_zone_base_module
    ON hros_sal_op_log (zone, base_id, module, id DESC) WHERE deleted = FALSE;

-- ---------- 4. 扩 hros_sal_item.value_kind 值域加入 17「基地项目绩效」 ----------
ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item ADD CONSTRAINT hros_sal_item_value_kind_check
    CHECK (value_kind IN (1, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12, 13, 14, 15, 16, 17));
