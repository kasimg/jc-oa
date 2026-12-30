-- V77 (字典快捷入口二期 T1, 2026-10-21): 受限「字典项新增」权限点 act:dict.add (V72 同款四环之一环)。
--   快捷入口独立写端点 POST /api/system/dictAppend 挂本点, 与 act:dict 管理点分离 (dict 仍管
--   修改/删除/全量覆写); 树节点挂 1219 page:sysadmin 名下照 1213 act:dict 先例 (visible=1 隐藏行)。
--   授权先只 admin(1) (sys_role_menu 留痕轨, 照 V65/V71 授 admin 先例; 其他角色要不要放收工时
--   拍板, 载体 2-12 不动 → 三总监载体快照计数不变)。seed auth.sql 同批双写 (V48 纪律: migration
--   + seed 同批数据值, 防 seed 重放抹键); admin 的 can 走 SysadminConstants.ADMIN_EXTRA_CAN 补键
--   (SysadminDomainTest 钉)。幂等只增: ON CONFLICT DO NOTHING, 零 DELETE。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1231, 1219, '字典项新增（快捷入口）', 2, NULL, NULL, 'act:dict.add', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 1231) ON CONFLICT (role_id, menu_id) DO NOTHING;
