-- =====================================================================
-- V153__hros_payroll_special_deduct.sql — 薪酬「个税」刀 (全量复刻刀4/10)
--   * hros_sal_special_deduct 专项附加扣除台账: 员工×年度×扣除项一行 (uk), 月度扣除额。
--     扣除项七类码位 (词面自拟对齐法定专项: 子女教育/继续教育/大病医疗/住房贷款利息/
--     住房租金/赡养老人/3岁以下婴幼儿照护); 刀4 起累计预扣应纳税所得额减除
--     Σ(月度扣除额)×累计月数 (原站 special_deduction_{filter_list,edit,cumulative} 形态)。
--     CSV 批量导入走应用层解析 (无 xlsx 解析依赖, 共识 Q11; 资产导入先例)。
--   引擎翻案同步 (无表结构变更): 个税累计预扣三档极简口径翻案为法定七档 (税率级距表
--   V150 hros_sal_tax_bracket method=1), 劳务报酬定率减除 (method=2) 与非累计预扣
--   (method=3 按月换算表) 随薪资组 tax_method 生效; 常量段 TAX_BRACKET_*/TAX_RATE_*/
--   TAX_QUICK_* 三档散常量停用 (保留供历史口径对账, 不再被引擎消费)。
--   口径: 软删审计列照 V150。
-- =====================================================================

CREATE TABLE hros_sal_special_deduct (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id    BIGINT       NOT NULL,       -- hros_employee
    stat_year      SMALLINT     NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    item           SMALLINT     NOT NULL CHECK (item BETWEEN 1 AND 7),
                   -- 1 子女教育 / 2 继续教育 / 3 大病医疗 / 4 住房贷款利息 / 5 住房租金
                   -- / 6 赡养老人 / 7 3岁以下婴幼儿照护
    monthly_amount NUMERIC(10,2) NOT NULL DEFAULT 0 CHECK (monthly_amount >= 0),
    remark         VARCHAR(200) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_special_deduct ON hros_sal_special_deduct (employee_id, stat_year, item)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_sal_special_deduct_emp ON hros_sal_special_deduct (employee_id, stat_year);
COMMENT ON TABLE hros_sal_special_deduct IS '专项附加扣除台账 (员工×年度×扣除项; 累计预扣减除单源)';
