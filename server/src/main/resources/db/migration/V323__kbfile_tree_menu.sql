-- V323: 公司资料树权限面 (公司资料树刀 S3, 2026-12-16; 权限树两节点, 挂「行政」grp 1173 名下)
--   两行落 auth.sql 前缀树 (SysadminPermCatalog 只认前缀行):
--     menu:kbfiletree  公司资料树菜单可见 (path kbfiletree, 与 1226 menu:kbfiles 平级 order 70→71 顺延);
--     page:kbfiletree  页面行 (visible=1 隐藏行, 页面点语义, 照 1227 page:kbfile 先例挂菜单行名下)。
--   复用 act 点不新造 (用户拍板): 目录增删改名+传文件挂既有 act:kbfile.upload, 删文件双语义照
--   kb_file.remove (删自己无需点/删他人要 act:kbfile.deleteAny), 本迁移零新 act 行。
--   授予: 全员可读语义 = 全部内部角色 (2-12 除 supplier(4), 照 V65+V66 终态形状) 默认勾
--   menu:kbfiletree 一键 —— 点集载体 (sys_field_data, nav 的 menus 集认载体 menu: 去前缀) +
--   sys_role_menu (喂写闸/@perm.has) 双轨同批 (V48 纪律: migration + seed 同批数据值, 防 seed 重放抹键);
--   page 行不默认授, 要用走权限页勾选。admin(1) 两行显式授照 V65 形状 (PointGate 下 admin 基线恒通)。
--   supplier 两道外闸不变: ① 菜单不授 (本迁移角色轨不含 4); ② 读键 denyBases:[supplier]
--   (permission-policy.json, S1 已落) —— 本刀不加第三轨。
--   插法照 V189: setval 对齐 + perms 锚定 INSERT…SELECT…WHERE NOT EXISTS 免固定 id
--   (交付库序列已过 1233, 显式 id 会撞行, 照 auth.sql §13 注); 载体 UPDATE 照 V189 5a
--   base<>supplier 守卫幂等, 覆盖派生角色 (approval_staff 等非 supplier 载体同追)。
--   幂等只增 (P1/auth.sql §5 风格): ON CONFLICT DO NOTHING + 载体追加带守卫, 零 DELETE。

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1173, '公司资料树', 1, 'kbfiletree', 'kbfiletree/index', 'menu:kbfiletree', 'folder-tree', 71, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:kbfiletree');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '公司资料树页（目录树上传下载）', 1, NULL, NULL, 'page:kbfiletree', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:kbfiletree'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:kbfiletree');

-- admin 两行显式授 (菜单/页面; 基线恒通, 勾全留痕照 V46/V54/V65 先例)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:kbfiletree', 'page:kbfiletree')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 内部角色授 menu 行 (V65 授 2-12 + V66 收回 supplier(4) 的终态 = 2/3/5-12 十角色;
-- 派生角色不进此轨, 其可见性走载体轨 —— 照 kbfiles 终态口径)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'menu:kbfiletree'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- 载体点集 (幂等追加; 生产 Flyway-only 无载体行时命中 0 行 no-op; 照 V189 5a 覆盖派生角色)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:kbfiletree"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:kbfiletree"]'::jsonb;