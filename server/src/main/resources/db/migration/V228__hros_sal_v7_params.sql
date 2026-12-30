-- =====================================================================
-- V228__hros_sal_v7_params.sql — 工资考勤全链刀①「甲方 v7 薪酬细则」企业参数化 (总计划 G1)
--   〔让号 2026-11-09〕原号 V196 (刀① 11-02 预留位, 分支未合期间 main 已推进到 V227, 低号会被
--   Flyway 视为乱序拒绝) → 随薪酬引擎组件化刀改号, 内容不变。
--   * hros_sal_company_settings 加三列 (企业设置单行, 计算口径参数单源; 调整留痕走
--     hros_sal_op_log, 写侧 settings/save 已有 opLog 通道):
--     - ot_hourly_wage          加班时薪 (元/h): D7 加班补助 = 月报 overtime_pay_minutes
--                               ÷ 60 × 本参数; 来源 = 考勤封账折钱分钟 (刀②写入, v8 §5/C4)。
--     - sick_leave_percent      病假比例: D5 病假扣除 = 日工资 × 本参数 × 病假派生天数
--                               (月报 sick_leave_days)。
--     - seniority_pay_per_year  工龄系数 (元/年): D1 工龄工资 = 入职年限(至当月向下取整)
--                               × 本参数。V150 的 seniority/work_years 两开关本刀起有引擎
--                               消费者 (任一开 = 计工龄工资, 本仓司龄与工龄同源 hire_date)。
--   * 默认值 = 甲方 v7 DEFAULT_PARAMS (30 / 40% / 50, oa-src payroll.js 实证); NOT NULL
--     DEFAULT 直接覆盖存量单行, 无需 UPDATE。取值闸 (非负/列宽) 在写侧 PayrollFormatGate。
--   口径: 只加列不改既有列; 刀②的 hros_att_monthly 新列 (请假/加班/公差 min + archive_status)
--   由刀②迁移自建, 本迁移不触碰考勤侧表。
-- =====================================================================

ALTER TABLE hros_sal_company_settings
    ADD COLUMN ot_hourly_wage         NUMERIC(10,2)  NOT NULL DEFAULT 30
        CHECK (ot_hourly_wage >= 0),
    ADD COLUMN sick_leave_percent     NUMERIC(5,4)   NOT NULL DEFAULT 0.4000
        CHECK (sick_leave_percent >= 0 AND sick_leave_percent <= 1),
    ADD COLUMN seniority_pay_per_year NUMERIC(10,2)  NOT NULL DEFAULT 50
        CHECK (seniority_pay_per_year >= 0);
COMMENT ON COLUMN hros_sal_company_settings.ot_hourly_wage IS
    '加班时薪 元/h (v7 细则 D7 加班补助折算; 默认 30, 来源 = 月报 overtime_pay_minutes)';
COMMENT ON COLUMN hros_sal_company_settings.sick_leave_percent IS
    '病假比例 (v7 细则 D5 病假扣除 = 日工资×比例×病假天数; 默认 0.4)';
COMMENT ON COLUMN hros_sal_company_settings.seniority_pay_per_year IS
    '工龄系数 元/年 (v7 细则 D1 工龄工资 = 入职年限×系数; 默认 50, V150 两开关任一开生效)';
