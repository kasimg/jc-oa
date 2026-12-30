-- =====================================================================
-- V229__hros_sal_group_calc_standard.sql — 薪资组「计算口径」二选一 (总计划 D9, 刀①)
--   〔让号 2026-11-09〕原号 V197 (刀① 11-02 预留位, 分支未合期间 main 已推进到 V227, 低号会被
--   Flyway 视为乱序拒绝) → 随薪酬引擎组件化刀改号, 内容不变。
--   * hros_sal_group 加 calc_standard: 1 原站通用 (V152 考勤计薪规则: 扣款基数三档 ×
--     百分比 + 单次扣额, 引擎现状) / 2 甲方 v7 细则 (D1 工龄工资 / D2 全勤奖三条件 /
--     D3-D6 日工资与请假日折扣 / D7 加班补助, 见 PayrollV7CalcSupport)。
--   * 两口径并存不叠加: 计算引擎按组口径二选一分派 (PayrollMonthlyCalculateWriteService),
--     v7 口径不读 hros_sal_att_rule, 旧口径行为逐字不动 (回归闸在集成测试)。
--   * 存量组默认 1 不变 (列默认值); 新建组默认 2 (写侧 Factory 兜底, 未显式传 1 的新组走 v7)。
--   * 〔划界改口 2026-11-02 刀①〕V152__hros_payroll_rules.sql 头注「加班费不进算薪引擎」
--     的划界自本迁移起废止: 加班补助进引擎 (来源 = hros_att_monthly overtime_pay_minutes,
--     刀②封账写入), 迁移文件本体按红线 17 (已落库版本只追加不改) 字节不动, 改口以本注为准。
--   口径: 只加列; DB CHECK 钉值域, 非法码走写侧 GROUP_MODE_INVALID 同族闸。
-- =====================================================================

ALTER TABLE hros_sal_group
    ADD COLUMN calc_standard SMALLINT NOT NULL DEFAULT 1 CHECK (calc_standard IN (1, 2));
COMMENT ON COLUMN hros_sal_group.calc_standard IS
    '计算口径 1 原站通用 (V152 考勤计薪规则)/2 甲方 v7 细则 (D1-D7; 并存不叠加, 新建默认 2)';
