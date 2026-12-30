-- =====================================================================
-- V232__sal_value_kind_10_hire_prorate.sql — C 刀入职折算扣款 (薪酬项目模型计划 §7.4):
--   * hros_sal_item.value_kind 值域 1~8 → 加 10 (kind 10 入职折算扣款, 单源
--     PayrollItemValueKindEnum; 9 超量绩效留给 D 刀随刀加)。9 号扣减引擎 (月中入职
--     折算以扣减行表达): 基准固定列全额入单, 扣款 = 固定列合计 × (全月应出勤 −
--     在职应出勤) ÷ 全月应出勤; 反算口径组不折; 无配置 (纯日历口径零参数)。
--   * 无 seed: kind 10 自建可选 (selfCreatable), 各组模板自行勾选加列 (V230 共识 14 同口径,
--     不自动挂模板、不播种系统项目)。
--   * 全月应出勤出数走考勤域读窗口 AttendanceShouldDaysQuery (K 型窗口, 无迁移无历史回填),
--     不在本迁移面。
--   口径: 只换 CHECK 值域 (V230 先例); 不碰既有行。
-- =====================================================================

ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item
    ADD CONSTRAINT hros_sal_item_value_kind_check CHECK (value_kind IN (1, 2, 3, 4, 5, 6, 7, 8, 10));
COMMENT ON COLUMN hros_sal_item.value_kind IS
    '计算类型 (组件类型能力表 1 固定/2 考勤折算/3 个税/4 工龄/5 事假/6 病假/7 日报及迟到早退/8 加班/10 入职折算扣款; PayrollItemValueKindEnum; 自建可选 1/4~8/10, 2/3 只由播种指定)';
