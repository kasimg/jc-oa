-- V51: 资产看板权限面 (批次 8 AB8; oa-src 10-16 看板同步的权限件, 前端消费归 AB7)
--   两行落 auth.sql 前缀树 (grp:/menu:/page:/act: 目录树, SysadminPermCatalog 只认前缀行):
--     1224 menu:assetboard  挂「行政」grp 1173 名下, 与 1187 menu:assets 平级 (order_num 50→60 顺延);
--     1225 act:asset.board  看板读点 (台账看板页签 + 独立页 /assetboard 都认它), 挂 1224 名下。
--   功能点先于端点落地 = V37 先例 (操作审计点先行, 行只承载功能点语义); AB2 看板读端点挂点后,
--   生成器才把 asset.board 收进 writeAcl/allPoints —— 本刀零 Java, policy JSON 零漂移 (--check 过),
--   金矩阵计数不动 (30 读键 / 107 端点 / 57 点 / 300 格), 登记留痕见本批提交信息。
--   授予: admin 显式授 (V46 先例形状, PointGate 下 admin 基线恒通) + 四预置角色 gm(8)/bdirector(7)/
--   hr(10)/odirector(12) —— oa-src 同口径 (总经办/运营总监/商务总监/人事)。任务面 bold 清单里的
--   pdirector 判为 odirector 笔误: oa-src 未授项目总监, 且 pdirector 缺资产读键 (page:assets 不在
--   点集载体也不在 sys_role_menu), 授看板即复刻「总监读不动资产三张表」的坑, 故不授不补, 要授走
--   权限页勾选; odirector 随 gm/bdirector 必授 (P1 并集快照「与商务总监/总经办同点集」不变量)。
--   四角色资产读键已核「已齐」: 点集载体与 sys_role_menu 双轨均持 menu:assets/page:assets/
--   act:asset.edit (auth.sql §4 行 + (7/8/10/12, 1187-1189) 授行), 资产三键表级 readAcl 本就
--   readRoles=["*"] denyBases=[] 全员可读 —— 无需补键。
--   点集载体 (sys_field_data) 同批追加: nav 的 menus 集认载体 (menu: 去前缀), sys_role_menu 行只喂
--   写闸/@perm.has, 双轨都要有 (V48 纪律: 改权限纪律 = migration + seed 同批数据值 UPDATE,
--   auth.sql §4 载体本提交同步追加, 防 seed 重放抹键); admin 走 WILDCARD/ADMIN_EXTRA_CAN 不进载体。
--   幂等只增 (P1/auth.sql §5 风格): ON CONFLICT DO NOTHING + 载体追加带含守卫, 零 DELETE。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1224, 1173, '资产看板', 1, 'assetboard', NULL, 'menu:assetboard', 'chart', 60, 0, 0),
    (1225, 1224, '资产看板读点（台账看板页签与独立页同认）', 2, NULL, NULL, 'act:asset.board', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 1224), (1, 1225),
    (7, 1224), (7, 1225),
    (8, 1224), (8, 1225),
    (10, 1224), (10, 1225),
    (12, 1224), (12, 1225)
ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data SET data = jsonb_set(data, '{points}',
    (data->'points') || '["menu:assetboard", "act:asset.board"]'::jsonb)
WHERE biz_object = 'sysadmin.role' AND biz_id IN (7, 8, 10, 12)
  AND jsonb_typeof(data->'points') = 'array'
  AND NOT data->'points' @> '["menu:assetboard"]'::jsonb;
