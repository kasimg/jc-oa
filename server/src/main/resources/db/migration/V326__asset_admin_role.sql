-- =====================================================================
-- V326__asset_admin_role.sql — 资产管理员预置角色 (固资数据权限刀切片2, 2026-12-17)
--   拍板 (grill-me Q2b/Q3): 新预置角色 assetadmin, base=employee 最小权限,
--   只授资产域职能: menu:assets/page:assets + act:asset.edit + act:asset.issue
--   + act:asset.board(看板) + act:asset.repairClose (登记修复现仅 admin, 本刀放开给管理员)。
--   数据范围不挂角色 (§12 方案 D: 挂账号 sys_user.data_scope, sysadmin 系统账号页签配)。
--   形状照 V106/V107 (approval_staff) 先例: sys_role 行 + sys_field_data 载体
--   (points 权威轨, /sysadmin/me role.menus 单源) + sys_role_menu 粗轨 (若依 perms)。
--   菜单行 1187/1188/1189/1224/1225/1230/1233 已在 V78/V54/V72/V80 落库, 不重复插。
--   幂等: INSERT 均带存在性守卫/ON CONFLICT, 重放零副作用。
--   dev seed 侧同值双写: db/seed/auth.sql 追加块 (按 role_key 幂等, 不硬编码 id, 见「批次 固资数据权限」段)。
-- =====================================================================

-- 1) 角色行 (is_preset=true 预置; 序列从 13 起, 照 V106 下限对齐先例抬 12→13)
SELECT setval('sys_role_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_role), 12));

INSERT INTO sys_role (name, role_key, order_num, data_scope, status, is_preset, remark)
SELECT '资产管理员', 'assetadmin', 120, 5, 0, TRUE,
       '固资数据权限刀: 资产台账/看板/分配/登记修复职能角色, 数据范围挂账号档 (sys_user.data_scope)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_role WHERE role_key = 'assetadmin' AND deleted = FALSE);

-- 2) 载体行 (points 权威轨, 照 V107 先例; base=employee 员工最小基线)
INSERT INTO sys_field_data (biz_object, biz_id, data)
SELECT 'sysadmin.role', r.id,
       '{"base":"employee","points":["menu:assets","page:assets","act:asset.edit","act:asset.issue","act:asset.board","act:asset.repairClose"]}'::jsonb
  FROM sys_role r
 WHERE r.role_key = 'assetadmin' AND r.deleted = FALSE
   AND NOT EXISTS (
       SELECT 1 FROM sys_field_data f
        WHERE f.biz_object = 'sysadmin.role' AND f.biz_id = r.id AND f.deleted = FALSE);

-- 3) 粗轨 (若依 perms, 只增不删; 菜单行按 perms 反查, 不硬编码 id)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'assetadmin' AND r.deleted = FALSE
   AND m.perms IN ('menu:assets', 'page:assets', 'act:asset.edit',
                   'act:asset.issue', 'act:asset.board', 'act:asset.repairClose')
ON CONFLICT (role_id, menu_id) DO NOTHING;
