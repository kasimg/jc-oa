-- =====================================================================
-- V249__payroll_tax_bonus_manual.sql — 个税/年终奖改手动型 (2026-11-12 拍板, 刀 1b)
--   * 背景: 财务在 app 上动态申报个税, 系统内不必自算。个税列 (V119 播种 kind 3) 由
--     「引擎派生」改为「手填列」: 月度单里财务直接填税额, 值落 tax_amount 且仍排除在
--     应税/应发聚合外 (PayrollMonthlyCalculateWriteService.isTax 按类型码判)。
--   * 年终奖整页退役: 台账表/计税方式/申报表导出全部删除, 年终奖变薪资项目里的普通项目
--     (固定值或手填), 随月度单走。
--   * 专项附加扣除台账退役: 个税不再自动算, 减除额表无消费方。
--   * 税率字典退役: 级距表/规则表无消费方 (法定口径改由财务在 app 侧掌握)。
--   * 组计税方式退役: tax_method 列在两个消费方 (个税引擎/年终奖计税) 都退役后无意义;
--     列保留不删 (V152 加列, 删列会拖数据), 仅停止读写。
--   * 历史值: 已生成月度单的 tax_amount 原样保留 (报表年度个税照读), 不迁移不清理。
-- =====================================================================

-- ==== 1. 个税项目: 类型词面 + 四布尔收敛 (手填扣项, 不进应发/不计税, 进实发) ====
UPDATE hros_sal_item
   SET value_kind = 3,
       category = 2,
       include_gross = FALSE,
       taxable = FALSE,
       include_net = TRUE,
       include_cost = FALSE
 WHERE name = '个人所得税' AND deleted = FALSE;

-- ==== 2. 退役专项附加扣除台账 (V153) ====
DROP TABLE IF EXISTS hros_sal_special_deduct;

-- ==== 3. 退役年终奖台账 (V156) ====
DROP TABLE IF EXISTS hros_sal_annual_bonus;

-- ==== 4. 退役税率字典 (V150 规则表 + 级距表; 只读种子, 无写端点) ====
DROP TABLE IF EXISTS hros_sal_tax_bracket;
DROP TABLE IF EXISTS hros_sal_tax_rule;

-- ==== 5. 退役权限点 (个税/年终奖写点; V235 授予的角色映射随菜单行删) ====
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms IN ('payroll.tax.edit', 'payroll.bonus.edit'));
DELETE FROM sys_menu WHERE perms IN ('payroll.tax.edit', 'payroll.bonus.edit');

-- ==== 6. 退役读键 (V235 写入 sys_field_data.points 的两枚) ====
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         (data->'points') - 'payroll.tax.edit' - 'payroll.bonus.edit', TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND data->'points' ?| ARRAY['payroll.tax.edit', 'payroll.bonus.edit'];
