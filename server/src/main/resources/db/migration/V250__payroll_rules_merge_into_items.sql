-- 1c 刀 V250: 计薪规则六族收编进薪资项目
-- 考勤计薪参数 → 项目配置 deduct (含按组覆写) / 津补贴 → 项目配置值 default_amount /
-- 计时 → 新计算类型 12 (时薪绑基数项 × 组月工时) / 绩效与计件四表零消费方直接退役。
--
-- 数据面已核 (2026-11-12): 六表在开发库 1 行 (E2E 默认考勤规则, 取值与 PayrollProps 极简口径缺省一致)、
-- dev4 库 0 行、测试环境 0 行、生产库 0 行 —— DROP 无数据损失。

-- 0. 计算类型 CHECK 放宽到 12 (计时工资)
ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item ADD CONSTRAINT hros_sal_item_value_kind_check
    CHECK (value_kind IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11, 12));

-- 1. 六表退役 (零外键零反向引用, 见 V152 头注)
DROP TABLE IF EXISTS hros_sal_att_rule;
DROP TABLE IF EXISTS hros_sal_allowance;
DROP TABLE IF EXISTS hros_sal_perf_plan;
DROP TABLE IF EXISTS hros_sal_piece_product;
DROP TABLE IF EXISTS hros_sal_piece_plan;
DROP TABLE IF EXISTS hros_sal_time_plan;

-- 2. 计薪规则菜单与授权退役 (V235 插的副本在此删除; V235 恒早于本迁移, 无需回改历史迁移)。
--    perms 用 IN 单元素形态 = scripts/reconcile-perm-dir.sh 认的按值扣减写法 (等值语义同 =)
DELETE FROM sys_role_menu WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms IN ('payroll.rule.edit'));
DELETE FROM sys_menu WHERE perms IN ('payroll.rule.edit');
UPDATE sys_field_data SET data = jsonb_set(data, '{points}',
       (data->'points') - 'payroll.rule.edit', TRUE)
 WHERE biz_object = 'sysadmin.role' AND data->'points' ? 'payroll.rule.edit';
