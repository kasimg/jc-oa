-- =====================================================================
-- V272__payroll_retire_settings_minwage_points.sql — 设置/最低工资/设置签权限码退役
--   * V271 两表退役后, settings/min-wage 端点已出 readAcl/writeAcl,
--     payroll.minwage.edit / payroll.settings.edit 两枚按钮点零消费;
--     设置签 (act:payroll.nav.config.settings) 随设置页退役 (页签 7→6)。
--   * V235 授点刀 / V256 页签点刀写入的目录行与角色载体点一并清零,
--     新库 (按序重放) / 老库 (增量执行) 终态一致。
-- =====================================================================

-- ==== 1. 退役目录行 (V235 两按钮点 + V256 设置签) ====
DELETE FROM sys_role_menu
 WHERE menu_id IN (SELECT id FROM sys_menu
                    WHERE perms IN ('payroll.minwage.edit', 'payroll.settings.edit',
                                    'act:payroll.nav.config.settings'));
DELETE FROM sys_menu WHERE perms IN ('payroll.minwage.edit', 'payroll.settings.edit', 'act:payroll.nav.config.settings');

-- ==== 2. 退役角色载体里的三点 (V235/V256 写入 sys_field_data.points 的枚) ====
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         (data->'points') - 'payroll.minwage.edit' - 'payroll.settings.edit'
         - 'act:payroll.nav.config.settings', TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND (data->'points' ? 'payroll.minwage.edit'
        OR data->'points' ? 'payroll.settings.edit'
        OR data->'points' ? 'act:payroll.nav.config.settings');