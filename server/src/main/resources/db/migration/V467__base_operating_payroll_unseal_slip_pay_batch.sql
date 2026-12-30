-- =====================================================================
-- V467__base_operating_payroll_unseal_slip_pay_batch.sql — 基地反封账、电子工资条版控与工资发放快照 (ticket 09)
--   口径 (ADR-0014 / 09-base-payroll-unseal-slip-pay-batch.md):
--     1) hros_sal_slip_row 新增 seal_version INTEGER NOT NULL DEFAULT 0:
--        记录该工资条行生成时来源 hros_sal_group_month.seal_version，供电子工资条批按当前封账版本防重;
--        反封账重算并重新封账后 seal_version 递增，允许对变更人员重发新版工资条。
--     2) hros_sal_payslip 新增 bank_name / wage_card_no (可空):
--        zone=2 基地工资发放批建批时固化员工收款银行与卡号快照，不随事后改卡漂移;
--        zone=0/1 本部两区保持空值沿用原查询口径，零影响。
--     3) 辅助部分索引加速按 (zone, base_id, ...) 查询。
-- =====================================================================

ALTER TABLE hros_sal_slip_row
    ADD COLUMN IF NOT EXISTS seal_version INTEGER NOT NULL DEFAULT 0;

DO $$
BEGIN
    IF NOT EXISTS (
        SELECT 1 FROM pg_constraint WHERE conname = 'ck_hros_sal_slip_row_seal_ver'
    ) THEN
        ALTER TABLE hros_sal_slip_row
            ADD CONSTRAINT ck_hros_sal_slip_row_seal_ver CHECK (seal_version >= 0);
    END IF;
END $$;

COMMENT ON COLUMN hros_sal_slip_row.seal_version IS '封账版本号 (V467): 生成工资条时来源 hros_sal_group_month.seal_version';

CREATE INDEX IF NOT EXISTS idx_hros_sal_slip_row_zone_base_emp
    ON hros_sal_slip_row (zone, base_id, employee_id) WHERE deleted = FALSE;

ALTER TABLE hros_sal_payslip
    ADD COLUMN IF NOT EXISTS bank_name VARCHAR(100),
    ADD COLUMN IF NOT EXISTS wage_card_no VARCHAR(50);

COMMENT ON COLUMN hros_sal_payslip.bank_name IS '收款银行快照 (V467: zone=2 建批固化)';
COMMENT ON COLUMN hros_sal_payslip.wage_card_no IS '收款卡号快照 (V467: zone=2 建批固化)';

CREATE INDEX IF NOT EXISTS idx_hros_sal_payslip_zone_base_period
    ON hros_sal_payslip (zone, base_id, stat_year, stat_month) WHERE deleted = FALSE;
