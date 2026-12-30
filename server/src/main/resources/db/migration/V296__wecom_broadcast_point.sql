-- =====================================================================
-- V296__wecom_broadcast_point.sql — 企微客户群群发 API 刀 (2026-12-15)
--   * 新树点 act:wecom.broadcast (menu_type=2 按钮行, visible=1 隐藏行照 V80 先例):
--     建群发任务 POST /api/wecom/broadcast 与回查执行结果 POST /api/wecom/broadcast/result
--     同点管 (建查同点, 专用账号 office-agent 只授该点 = 最小权限)。
--   * parent = page:sysadmin 系统管理页节点 (照 V260 act:sysadmin.job 同形, 不新建 page 节点)。
--   * admin 走 menus=["*"] 基线恒通 (PointGate.holds admin 恒真), 不进 sys_role_menu 授权轨
--     (V294 口径); 业务角色零预授权 —— 运行期在权限页发放 (载体 points / 若依 perms 两轨任一命中即过闸)。
--   * seed auth.sql 同批双写 (V48 纪律: migration + seed 同批数据值, 防 seed 重放抹键)。
--   * 幂等只增: NOT EXISTS 守卫, 重放同值零副作用; 无新业务表 (群发纯透传不落库)。
--   测试库 (Flyway-only, 不灌 auth.sql) 目录行照插 (SysadminPermCatalog 从 sys_menu 现取)。
-- =====================================================================

-- 取号前 setval 对齐 (母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id); V256/V294 先例)
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '企微客户群群发（建群发任务与回查执行结果）', 2, 'act:wecom.broadcast', 196, 1, 0 FROM sys_menu p
 WHERE p.perms = 'page:sysadmin'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:wecom.broadcast');