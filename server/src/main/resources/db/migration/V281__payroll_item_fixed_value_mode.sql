-- 薪酬基准值表格与月度单锁定 (2026-11-27):
-- 固定值类型薪资项目分「基准值」/「每月手填」两类 (方案 D13/D32/D39)。
-- 存量固定值项目一律归基准值; 预置「绩效工资」例外归每月手填 (D32); 两个基数项保持基准值 (D13)。
ALTER TABLE hros_sal_item
    ADD COLUMN fixed_value_mode SMALLINT NOT NULL DEFAULT 1;

ALTER TABLE hros_sal_item
    ADD CONSTRAINT hros_sal_item_fixed_value_mode_check CHECK (fixed_value_mode IN (1, 2));

COMMENT ON COLUMN hros_sal_item.fixed_value_mode IS
    '固定值类型分类 1 基准值/2 每月手填 (非固定值恒 1; PayrollItemFixedModeEnum)';

UPDATE hros_sal_item SET fixed_value_mode = 2 WHERE name = '绩效工资' AND deleted = FALSE;