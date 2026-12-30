-- =====================================================================
-- V234__sal_value_kind_9_over_qty.sql — D 刀超量绩效 (薪酬项目模型计划 §三 kind 9 / §7.1):
--   * hros_sal_item.value_kind 值域 1~10 (V232 留 9 给本刀) → 加 9 (kind 9 超量绩效, 单源
--     PayrollItemValueKindEnum)。乙类事实引擎 (PayrollOverQtyEngine): 公式 =
--     Σ(各单位超量值 × 单位单价), 多单位/多任务求和; config = {"projectId","projectCode",
--     "unitPrices":[{unit,price}]} —— projectId 单选绑定约定项目 (事实 join 键, prj_project
--     内部序号), projectCode 回显快照, unitPrices 单位清单取自该项目计价配置。
--   * 事实源 = D0 量结接口: base_task_settle (task_id, ym) 唯一 = 定稿标记 →
--     base_task_settle_row.over_qty × 任务计价组合; 定稿闸 (SAL-1120) 绑定项目下全部
--     未终止任务当月未点结整批拒。无 seed: kind 9 自建可选 (照 kind 10 同口径, 不播种系统项目)。
--   口径: 只换 CHECK 值域 (V230/V232 先例); 不碰既有行。
-- =====================================================================

ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item
    ADD CONSTRAINT hros_sal_item_value_kind_check CHECK (value_kind IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10));
COMMENT ON COLUMN hros_sal_item.value_kind IS
    '计算类型 (组件类型能力表 1 固定/2 考勤折算/3 个税/4 工龄/5 事假/6 病假/7 日报及迟到早退/8 加班/9 超量绩效/10 入职折算扣款; PayrollItemValueKindEnum; 自建可选 1/4~9/10, 2/3 只由播种指定)';
