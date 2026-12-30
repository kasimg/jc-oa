-- =====================================================================
-- V155__hros_payroll_pay_batch.sql — 薪酬「工资发放」刀 (全量复刻刀6/10)
--   * hros_sal_pay_batch 发放批次 (启用 V118 预留的发放单域):
--     批 = 发放月份 × 选择的人员范围 (从已确认月度单拷列值快照), 状态机
--     1 待发放 → 2 审批中 (刀9 接发放审批型; 本刀直发通道绕过) → 3 已发放 / 4 审批拒绝。
--     「发放表不会影响工资表数据」(原站 payoff 词面语义): 批行是月度单快照, 不回写月度单。
--   * hros_sal_payslip 扩列启用 (V118 壳表): batch_id + item_values 快照 + gross_amount
--     + group_id/template_id 快照; net_pay/tax_amount 占位列转正消费。
--   * 银行代发 CSV (原站 salary/export_bank 形态): 批行 × 员工 wage_card_no/bank_name
--     (hros_employee 工资卡组投影, 刀6 扩 EmployeeRefMapper), 开户行缺省吃企业设置 bank_name。
--   〔自研定案〕发放审批刀9 接 (通过置已发放+站内信, 拒绝回待发放); 本刀只落状态机与直发。
-- =====================================================================

CREATE TABLE hros_sal_pay_batch (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50) NOT NULL,                 -- 批名 (未删行内唯一, 词面「X月工资发放」自拟)
    stat_year   SMALLINT    NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month  SMALLINT    NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    template_id BIGINT,                               -- 发放模板快照 (来源月度单)
    status      SMALLINT    NOT NULL DEFAULT 1 CHECK (status IN (1, 2, 3, 4)),
    pay_date    DATE,                                 -- 实发日期 (置已发放时写)
    remark      VARCHAR(200) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_pay_batch_name ON hros_sal_pay_batch (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_pay_batch IS '发放批次 (员工行见 hros_sal_payslip.batch_id; 快照口径不回写月度单)';

ALTER TABLE hros_sal_payslip
    ADD COLUMN batch_id    BIGINT,                          -- hros_sal_pay_batch (批行)
    ADD COLUMN group_id    BIGINT,                          -- 来源薪资组快照
    ADD COLUMN template_id BIGINT,                          -- 来源模板快照
    ADD COLUMN gross_amount NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN item_values JSONB NOT NULL DEFAULT '[]'::jsonb; -- 列值快照 ([{itemId,itemName,amount}])
CREATE INDEX idx_hros_sal_payslip_batch ON hros_sal_payslip (batch_id);
COMMENT ON TABLE hros_sal_payslip IS '发放批行 (员工×月; 列值快照自已确认月度单, V118 壳启用)';
