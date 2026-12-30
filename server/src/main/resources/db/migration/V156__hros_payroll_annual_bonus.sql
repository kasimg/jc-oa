-- =====================================================================
-- V156__hros_payroll_annual_bonus.sql — 薪酬「年终奖」刀 (全量复刻刀7/10)
--   * hros_sal_annual_bonus 年终奖台账: 员工×年度一行 (uk), 金额 + 计税方式二选一
--     (1 全年一次性奖金单独计税 = 金额÷12 找按月换算级距表 (V150 method=3) 单独算;
--      2 并入综合所得 = 不在此处计税, 由月度累计预扣侧并账〔自研定案: 本仓累计引擎按月,
--      并入口径登记为「随 12 月计薪单并入」, 台账只记金额〕)。
--   * 申报表 CSV (原站 salary_annual_bonus_export 形态): 按年出全年一次性奖金个税申报表
--     (员工/金额/折月应税/税率/速算扣除/应纳税额), 词面自拟。
--   口径: 软删审计列照 V150; tax_amount 不落库 (读时现算, 级距表只读种子防漂移)。
-- =====================================================================

CREATE TABLE hros_sal_annual_bonus (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT        NOT NULL,             -- hros_employee (员工×年度唯一)
    stat_year   SMALLINT      NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    amount      NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (amount >= 0),
    tax_mode    SMALLINT      NOT NULL DEFAULT 1 CHECK (tax_mode IN (1, 2)),
                -- 1 全年一次性奖金单独计税 / 2 并入综合所得
    remark      VARCHAR(200) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_bonus_emp_year ON hros_sal_annual_bonus (employee_id, stat_year)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_annual_bonus IS '年终奖台账 (员工×年度; 单独计税读时现算, 并入综合不在此计税)';
