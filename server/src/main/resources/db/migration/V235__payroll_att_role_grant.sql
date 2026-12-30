-- =====================================================================
-- V235__payroll_att_role_grant.sql — 薪酬与考勤月报操作权限分配刀
--   (TODO 总板 2026-11-10 薪酬全链 e2e 登记, 拍板定稿照做; 手册 docs/薪酬体系操作手册-2026-11.md §六)
--   * finance 授 payroll.* 全部 17 写点 (archive/bonus/group/item/member/minwage/monthly/
--     pay/report.export/rule/settings/settlement/slip.edit/slip.self/stop/tax/template.edit)
--     + attendance.monthly.finance (财务通过落档; slip.self 顺带 = 财务自助确认工资条);
--   * hr 授 attendance.monthly.seal (封账; unseal/adjust 同挂此点一并可达);
--   * employee 补自助四件 menu:my-attendance / attendance.confirm.self / menu:my-payslip /
--     payroll.slip.self —— approval_staff 已有的保持, employee 是补全员覆盖;
--   * 双轨照 V161 纪律: sys_menu 按钮行 + sys_role_menu 若依 perms 轨 (PointGate 第二腿,
--     UserPointsSource 经 sys_menu.perms 聚合) + sys_field_data 载体行 jsonb 追加
--     (权威轨, V112 教训: menus/点位下发与前端守卫吃载体); 授点不新增点 —— 全部词面
--     server 先行已在 permission-policy.json 挂格, 金矩阵数字基线不动。
--   * 全段幂等零 DELETE, 重放同值; seed 双写见 db/seed/auth.sql §12 追加块 (同值 SQL,
--     排 §4 整替快照之后重放一遍, 新库/老库终态一致, 照 §11 注释口径)。
--   * 角色按 role_key 定位不硬 id (生产可重放); employee 用 IN ('employee','staff') 双键
--     —— V4 建名 staff / seed 改名 employee (auth.sql §1), 两态库存其一, 双键兼容不破坏幂等。
--   * 测试库 (Flyway-only 不灌 auth.sql) 无 page:payroll/page:attend 宿主行与载体行 →
--     各段命中 0 行 no-op (V161 同款语义), 授权面由集成测试自造数
--     (BaseTestSupport.grantRolePoints 同构), 迁移幂等语义不受影响。
-- =====================================================================

-- ---------- 1. sys_menu 按钮行 (免 id, 照 V157/V161 先例; 取号前 setval 对齐 —— 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id)) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

-- payroll.* 十六写点挂薪酬页 (page:payroll, seed id 1098) 下; payroll.slip.self 已随 V157
-- 挂门户我的工资条下, 不重复插。宿主行只随 seed (auth.sql §3) 存在, 缺宿主 = 0 行 no-op。
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬归档', 2, 'payroll.archive.edit', 10 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.archive.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '年终奖方案', 2, 'payroll.bonus.edit', 20 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.bonus.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪资组', 2, 'payroll.group.edit', 30 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.group.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬项目', 2, 'payroll.item.edit', 40 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.item.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪资组成员', 2, 'payroll.member.edit', 50 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.member.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '最低工资', 2, 'payroll.minwage.edit', 60 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.minwage.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '月度薪资', 2, 'payroll.monthly.edit', 70 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.monthly.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '工资发放批', 2, 'payroll.pay.edit', 80 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.pay.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬报表导出', 2, 'payroll.report.export', 90 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.report.export');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '计薪规则', 2, 'payroll.rule.edit', 100 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.rule.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬设置', 2, 'payroll.settings.edit', 110 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.settings.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '薪酬结算单', 2, 'payroll.settlement.edit', 120 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.settlement.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '工资条批次', 2, 'payroll.slip.edit', 130 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.slip.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '停发与恢复', 2, 'payroll.stop.edit', 140 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.stop.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '专项扣除', 2, 'payroll.tax.edit', 150 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.tax.edit');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '计薪模板', 2, 'payroll.template.edit', 160 FROM sys_menu p
 WHERE p.perms = 'page:payroll' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'payroll.template.edit');

-- 考勤月报封账两点挂考勤页 (page:attend, seed id 1125) 下 (V199 只挂了点没进树, 本刀随授点补格)
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '考勤月报封账', 2, 'attendance.monthly.seal', 170 FROM sys_menu p
 WHERE p.perms = 'page:attend' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'attendance.monthly.seal');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT p.id, '考勤月报财务落档', 2, 'attendance.monthly.finance', 180 FROM sys_menu p
 WHERE p.perms = 'page:attend' AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'attendance.monthly.finance');

-- ---------- 2. sys_role_menu 若依 perms 轨 (粗粒度授权索引, 只增不删, 照 V161 4b/V157 先例) ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'finance' AND r.deleted = FALSE
   AND m.perms IN ('payroll.archive.edit', 'payroll.bonus.edit', 'payroll.group.edit',
                   'payroll.item.edit', 'payroll.member.edit', 'payroll.minwage.edit',
                   'payroll.monthly.edit', 'payroll.pay.edit', 'payroll.report.export',
                   'payroll.rule.edit', 'payroll.settings.edit', 'payroll.settlement.edit',
                   'payroll.slip.edit', 'payroll.slip.self', 'payroll.stop.edit',
                   'payroll.tax.edit', 'payroll.template.edit', 'attendance.monthly.finance')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'hr' AND r.deleted = FALSE
   AND m.perms = 'attendance.monthly.seal'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('employee', 'staff') AND r.deleted = FALSE
   AND m.perms IN ('menu:my-attendance', 'attendance.confirm.self', 'menu:my-payslip', 'payroll.slip.self')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 3. sys_field_data 载体行 jsonb 追加 (权威轨, 照 V161 4b 树点轨幂等追加; 灌 seed 库生效, 缺载体 = 0 行 no-op) ----------
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["payroll.archive.edit", "payroll.bonus.edit", "payroll.group.edit", "payroll.item.edit", "payroll.member.edit", "payroll.minwage.edit", "payroll.monthly.edit", "payroll.pay.edit", "payroll.report.export", "payroll.rule.edit", "payroll.settings.edit", "payroll.settlement.edit", "payroll.slip.edit", "payroll.slip.self", "payroll.stop.edit", "payroll.tax.edit", "payroll.template.edit", "attendance.monthly.finance"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'finance' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["payroll.archive.edit"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["attendance.monthly.seal"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'hr' AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["attendance.monthly.seal"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:my-attendance", "attendance.confirm.self", "menu:my-payslip", "payroll.slip.self"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND biz_id IN (SELECT id FROM sys_role WHERE role_key IN ('employee', 'staff') AND deleted = FALSE)
   AND data->'points' IS NOT NULL
   AND NOT data->'points' @> '["payroll.slip.self"]'::jsonb;
