-- =====================================================================
-- V259__payroll_drop_salary_stop.sql — 停薪名单功能退役
--   * 本刀整体删除「停薪名单」功能: 表与权限点一并退役; V151 建表语句不动
--     (历史迁移不改写, 新库按序执行后本刀 DROP 掉)。
--   * 停薪/恢复两端点 (POST /api/payroll/stop/stop|resume) 与 GET /api/payroll/stops
--     读端点随 Java 侧一并删除, 写点 payroll.stop.edit 无消费方。
--   * 存量操作记录 (hros_sal_op_log module=10 / action=15,16) 照读不清理。
-- =====================================================================

-- ==== 1. 退役停薪名单表 (V151) ====
DROP TABLE IF EXISTS hros_sal_stop;

-- ==== 2. 退役权限点 (停薪/恢复写点; V235 授予的角色映射随菜单行删) ====
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu WHERE perms IN ('payroll.stop.edit'));
DELETE FROM sys_menu WHERE perms IN ('payroll.stop.edit');

-- ==== 3. 退役角色载体里的该点 (V235 写入 sys_field_data.points 的枚) ====
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         (data->'points') - 'payroll.stop.edit', TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND data->'points' ? 'payroll.stop.edit';
