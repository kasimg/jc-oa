-- =====================================================================
-- V230__hros_sal_item_engine_kinds.sql — 薪酬项目组件化 (2026-11-09 拍板 16 条, 共识 2/7/13)
--   * hros_sal_item.value_kind 值域 1~3 → 1~8 (计算类型 = 组件类型能力表, 单源
--     PayrollItemValueKindEnum): 4 工龄工资 D1 / 5 事假扣除 D4 / 6 病假扣除 D5 /
--     7 日报及迟到早退扣款 D6 / 8 加班补助 D7 (D2 全勤判定并入 7 的全勤扣除, D3 日工资
--     为 5/6 共用基数式)。旧三码语义不变 (1 固定 / 2 考勤折算 / 3 个税派生)。
--   * hros_sal_item 加 calc_config JSONB (项目配置 = 审批「假种绑定」对应物):
--     {"dayWageBaseItemIds":[..], "fullAttendanceItemId":id|null} —— 引擎按绑定的项目 id
--     取基数列, 不按列名 (改名不影响); 空对象 = 未配置 (引擎折缺省绑定)。
--   * 五个系统项目按名幂等播种 (共识 13): 同名未删行已存在则跳过 (不改造手填行);
--     7 号类型带 calc_config 缺省绑定「全勤奖」按名解析 (存在才绑, NULL = 引擎缺省折警告)。
--     全勤奖不播 (定薪固定值项, 条件扣减走 7 号扣款行, 消除原站双扣)。
--   口径: 只加列 + CHECK 换值域 + 按名幂等 INSERT; 不碰既有行 (手填数据零漂移);
--   各组模板自行勾选加列 (共识 14, 不自动挂模板)。
-- =====================================================================

-- V120 以 ADD COLUMN 内联 CHECK 建约束 (无名, PG 自动命名 hros_sal_item_value_kind_check);
-- 换值域走「DROP 自动名 + ADD 新约束」, 撞名时按实际名调整 (append-only, 不改 V120)。
ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item
    ADD CONSTRAINT hros_sal_item_value_kind_check CHECK (value_kind IN (1, 2, 3, 4, 5, 6, 7, 8)),
    ADD COLUMN calc_config JSONB NOT NULL DEFAULT '{}'::jsonb;
COMMENT ON COLUMN hros_sal_item.value_kind IS
    '计算类型 (组件类型能力表 1 固定/2 考勤折算/3 个税/4 工龄/5 事假/6 病假/7 日报及迟到早退/8 加班; PayrollItemValueKindEnum; 自建可选 1/4~8, 2/3 只由播种指定)';
COMMENT ON COLUMN hros_sal_item.calc_config IS
    '项目配置 JSONB (计算类型绑定位: dayWageBaseItemIds 日工资基数项 / fullAttendanceItemId 全勤奖项; 引擎按项目 id 取基数列)';

-- 四布尔照 V119「考勤扣款」先例: 扣项参与应发/计税/实发 (减应税所得), 不进企业成本;
-- 应发项全参与 (含企业成本)。
INSERT INTO hros_sal_item (name, category, is_system, include_gross, taxable, include_net, include_cost, sort_order, value_kind)
SELECT v.name, v.category, TRUE, TRUE, TRUE, TRUE, v.category = 1, v.sort, v.kind
FROM (VALUES
    ('工龄工资',             1, 50, 4),
    ('事假扣除',             2, 60, 5),
    ('病假扣除',             2, 70, 6),
    ('日报及迟到早退扣款',   2, 80, 7),
    ('加班补助',             1, 90, 8)
) AS v(name, category, sort, kind)
WHERE NOT EXISTS (SELECT 1 FROM hros_sal_item i WHERE i.name = v.name AND i.deleted = FALSE);

UPDATE hros_sal_item
   SET calc_config = jsonb_build_object('fullAttendanceItemId',
        (SELECT id FROM hros_sal_item WHERE name = '全勤奖' AND deleted = FALSE LIMIT 1))
 WHERE name = '日报及迟到早退扣款' AND deleted = FALSE AND value_kind = 7
   AND calc_config = '{}'::jsonb
   AND EXISTS (SELECT 1 FROM hros_sal_item WHERE name = '全勤奖' AND deleted = FALSE);
