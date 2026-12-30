-- V80 (手动分配刀, 2026-10-22): 受限「资产分配」权限点 act:asset.issue (KB2/V65 同款四环之一环)。
--   手工流转「分配」方向正规化复活 (2026-10-20 收口拍板「要用再立」兑现): 台账行受限直写入口
--   POST /api/asset/issue (挂本点; 「闲置」且不在借才可登记, 同事务落 kind=1 领用流转,
--   dueOn 恒空 = 长期配发)。树节点挂 page:assets (1188) 名下照 1230 act:asset.repairClose
--   先例 (visible=1 隐藏行); 授权先只 admin(1) (sys_role_menu 留痕轨, 照 V71 授 admin 先例),
--   业务角色零预授权 —— 运行期在权限页手动发放 (载体 2-12 不动, 三总监载体快照计数不变)。
--   admin 的 can 走 SysadminConstants.ADMIN_EXTRA_CAN 补键 (SysadminDomainTest 钉)。
--   seed auth.sql 同批双写 (V48 纪律: migration + seed 同批数据值, 防 seed 重放抹键)。
--   幂等只增: ON CONFLICT DO NOTHING, 零 DELETE。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1233, 1188, '资产分配（闲置资产手动领用登记，闲置且不在借才可分配）', 2, NULL, NULL, 'act:asset.issue', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 1233) ON CONFLICT (role_id, menu_id) DO NOTHING;
