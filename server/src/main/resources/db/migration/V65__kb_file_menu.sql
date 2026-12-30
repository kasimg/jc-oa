-- V65: 公司资料权限面 (KB2; 权限树四节点, 挂「行政」grp 1173 名下)
--   四行落 auth.sql 前缀树 (grp:/menu:/page:/act:, SysadminPermCatalog 只认前缀行):
--     1226 menu:kbfiles          公司资料菜单可见 (path kbfiles, 与 1224 menu:assetboard 平级 order 60→70 顺延; 前端入口归 KB7);
--     1227 page:kbfile           页面行 (visible=1 隐藏行, 页面点语义, 照 1057 page:kb 先例挂菜单行名下);
--     1228 act:kbfile.upload     上传+编辑一把锁 (功能点先于端点落地照 V37/V54 先例, KB4 写端点挂点后生成器才收进 writeAcl);
--     1229 act:kbfile.deleteAny  删任意人的文件 (默认仅 admin 勾)。
--   本刀零 Java 端点, policy JSON 零漂移 (GenPermissionPolicy --check 过, PermissionPolicyFreshTest 钉)。
--   授予: 全员可读语义 = 全部普通角色 (2-12, admin 除外) 默认勾 menu:kbfiles 一键 —— 点集载体
--   (sys_field_data, nav 的 menus 集认载体 menu: 去前缀) + sys_role_menu (喂写闸/@perm.has) 双轨
--   同批 (V48 纪律: migration + seed 同批数据值, 防 seed 重放抹键); page/act 三键不默认授, 要用走
--   权限页勾选。admin(1) 四行显式授照 V46/V54 先例形状 (PointGate 下 admin 基线恒通; admin 走
--   WILDCARD/ADMIN_EXTRA_CAN 不进点集载体, 故载体 UPDATE 只碰 2-12)。
--   幂等只增 (P1/auth.sql §5 风格): ON CONFLICT DO NOTHING + 载体追加带守卫, 零 DELETE。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1226, 1173, '公司资料', 1, 'kbfiles', NULL, 'menu:kbfiles', 'folder', 70, 0, 0),
    (1227, 1226, '公司资料页（证照 / 制度 / 合同模板等公司级文件）', 1, NULL, NULL, 'page:kbfile', NULL, 0, 1, 0),
    (1228, 1227, '上传与编辑公司资料文件（含附件补传）', 2, NULL, NULL, 'act:kbfile.upload', NULL, 0, 1, 0),
    (1229, 1227, '删除任意人的公司资料文件', 2, NULL, NULL, 'act:kbfile.deleteAny', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1226), (1, 1227), (1, 1228), (1, 1229),
    (2, 1226), (3, 1226), (4, 1226), (5, 1226), (6, 1226),
    (7, 1226), (8, 1226), (9, 1226), (10, 1226), (11, 1226), (12, 1226)
ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data SET data = jsonb_set(data, '{points}',
    (data->'points') || '["menu:kbfiles"]'::jsonb)
WHERE biz_object = 'sysadmin.role' AND biz_id BETWEEN 2 AND 12
  AND jsonb_typeof(data->'points') = 'array'
  AND NOT data->'points' @> '["menu:kbfiles"]'::jsonb;
