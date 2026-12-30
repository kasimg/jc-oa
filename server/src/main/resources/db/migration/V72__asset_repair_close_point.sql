-- V71 (固定资产刀2, 2026-10-20): 受限「登记修复」权限点 act:asset.repairClose (KB2/V65 同款四环之一环)。
--   手工流转端点 /api/asset/flow 随本批退役, 维修闭环的唯一手工入口 = 新写端点 POST /api/asset/repairClose
--   (挂本点; 「维修中」才可登记, 同事务落 kind=5 修复流转 + asset_repair 置已完成)。
--   树节点挂 page:assets (1188) 名下照 1189 act:asset.edit / 1228 act:kbfile.upload 先例 (visible=1 隐藏行);
--   授权先只 admin(1) (sys_role_menu 留痕轨, 照 V65 授 admin 四行先例; 其他角色要不要放收工时拍板,
--   载体 2-12 不动 → 三总监载体快照计数不变)。seed auth.sql 同批双写 (V48 纪律: migration + seed
--   同批数据值, 防 seed 重放抹键); admin 的 can 走 SysadminConstants.ADMIN_EXTRA_CAN 补键 (SysadminDomainTest 钉)。
--   幂等只增: ON CONFLICT DO NOTHING, 零 DELETE。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1230, 1188, '登记修复（维修完成的受限登记入口，维修中才可登记）', 2, NULL, NULL, 'act:asset.repairClose', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 1230) ON CONFLICT (role_id, menu_id) DO NOTHING;
