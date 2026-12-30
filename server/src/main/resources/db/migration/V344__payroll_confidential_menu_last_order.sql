-- =====================================================================
-- V344__payroll_confidential_menu_last_order.sql — 保密区薪酬管理保持人事目录组末位
--
--   V341 将其改挂 grp:G4 时组内最大 order_num=140, 取 150 排组末;
--   其后 V342 在 grp:G4 新增 电子合同(160)/行政资产(170) 两个菜单节点,
--   导致 menu:payroll-confidential(150) 不再在组末, 集成测试
--   PayrollConfidentialZoneIntegrationTest.menuNodeHangsUnderHrPermissionGroup 红。
--   本迁移把 order_num 提到 180(>170), 与 seed §7/§24 同值双写; 幂等可重放。
-- =====================================================================

UPDATE sys_menu
   SET order_num = 180
 WHERE perms = 'menu:payroll-confidential'
   AND order_num IS DISTINCT FROM 180;
