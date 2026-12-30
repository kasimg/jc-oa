-- =====================================================================
-- V120__hros_payroll_monthly_engine.sql — hros 复刻「薪酬第二刀: 算薪引擎」列补齐
--   (决策基线: 第一刀六表 V118 的 hros_sal_monthly 只有壳列, 薪资项目无取值来源 ——
--    本刀按「现有表有什么用什么, 必要时补列」最小扩列, 不新建表)
--   1) hros_sal_item 补两列 (定薪来源与引擎列分派单源):
--      * default_amount  项目配置值 —— 月计薪单生成时的初始列值 (〔自研定案〕员工级
--        定薪/调薪档案流后置, 生成后金额在「待计算/已计算」态可逐单人工改值, 改值即回
--        待计算 dirty 口径);
--      * value_kind      取值方式 1 固定配置值 / 2 考勤折算 / 3 个税派生 —— 算薪引擎按
--        此分派「哪些列重算写值、哪些列吃快照值」; 写侧 item/save 恒造 1 (仿 is_system
--        防伪冒纪律, 2/3 只由本迁移给系统项目指定)。
--   2) V119 系统项目回填: 基本工资 8000 / 绩效工资 2000 (演示口径, 与考勤/招聘 seed
--      同量级全假数据); 考勤扣款 = 2 考勤折算; 个人所得税 = 3 个税派生 且 taxable 翻
--      FALSE (口径更正: 税项是计算引擎派生列, 不参与计税基数聚合 —— V119 定义面标
--      taxable=TRUE 会形成「税计入税基」循环, 〔自研定案〕在此钉死)。
--   3) hros_sal_monthly 启用单据列 (快照展开 + 派生合计, NUMERIC(12,2) BigDecimal 口径
--      红线 5; status 语义第二刀定案, 替换 V118「先建不流转」注释):
--      * item_values   列值快照 JSONB 有序数组 [{"itemId","itemName","valueKind","amount"}]
--        —— 生成时按组绑定模板的 item_ids 当刻展开 (项目名/取值方式一并快照, 后续改
--        模板/改项目名不影响已生成单; 停用项目不展开列, 落第一刀口径⑥);
--      * taxable_amount 当月应税所得 (计算时快照, 个税年度累计口径的加数单源 —— 避免
--        重算历史月时按当前项目定义回推漂移);
--      * gross_amount / tax_amount / net_amount 应发合计 / 个税代扣 / 实发合计;
--      * status 值域: 1 待计算 (生成初始/取消确认/人工改值后) → 2 已计算 → 3 已确认锁定;
--        非法迁移代码闸 SAL-104x (DB CHECK 维持 1~9 宽栏, 同 V118 风格)。
--   口径: 同 V118 —— 跨表逻辑外键不加 DB FK; 幂等闸 (同组同月重复生成拒) 在写侧,
--   既有 uk_hros_sal_monthly_emp_period 兜底。
-- =====================================================================

ALTER TABLE hros_sal_item
    ADD COLUMN default_amount NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN value_kind     SMALLINT      NOT NULL DEFAULT 1 CHECK (value_kind IN (1, 2, 3));
COMMENT ON COLUMN hros_sal_item.default_amount IS '项目配置值 (月计薪单生成初始列值; 员工级定薪后置〔自研定案〕)';
COMMENT ON COLUMN hros_sal_item.value_kind IS '取值方式 1 固定配置值/2 考勤折算/3 个税派生 (写侧 save 恒 1, 2/3 只由播种指定)';

UPDATE hros_sal_item SET default_amount = 8000, value_kind = 1 WHERE name = '基本工资'   AND deleted = FALSE;
UPDATE hros_sal_item SET default_amount = 2000, value_kind = 1 WHERE name = '绩效工资'   AND deleted = FALSE;
UPDATE hros_sal_item SET value_kind = 2 WHERE name = '考勤扣款'   AND deleted = FALSE;
UPDATE hros_sal_item SET value_kind = 3, taxable = FALSE WHERE name = '个人所得税' AND deleted = FALSE;

ALTER TABLE hros_sal_monthly
    ADD COLUMN item_values   JSONB         NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN taxable_amount NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN gross_amount  NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN tax_amount    NUMERIC(12,2) NOT NULL DEFAULT 0,
    ADD COLUMN net_amount    NUMERIC(12,2) NOT NULL DEFAULT 0;
COMMENT ON COLUMN hros_sal_monthly.status IS '单据状态 (第二刀定案): 1 待计算 / 2 已计算 / 3 已确认锁定 (非法迁移 SAL-104x 代码闸)';
COMMENT ON COLUMN hros_sal_monthly.item_values IS '列值快照 JSONB [{itemId,itemName,valueKind,amount}] (生成时按模板 item_ids 展开, 后续改模板不影响已生成单)';
COMMENT ON COLUMN hros_sal_monthly.taxable_amount IS '当月应税所得快照 (计算时写入, 个税年度累计加数单源)';
COMMENT ON TABLE hros_sal_monthly IS '月度计薪单 (员工×月; 生成→计算→确认锁定状态机, 算薪引擎第二刀启用)';
