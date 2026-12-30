-- V46: 角色字段 ACL 配置功能点目录行 (FA5; FA4 留痕「system:role:field-acl 无 sys_menu 目录行」收口)
--   走 V4 若依 perms 一路 (同 V37 先例): UserPointsSource 并轨的若依 perms 片段据此可授非 admin 角色;
--   grp:/menu:/page:/act: 前缀目录树不收此行 → 功能点树 UI 形状零变化 (tree/menuTree golden 不动)。
--   id 125 = V4 角色管理段 (120-124) 顺延; admin 显式授一行 (V37 同款, PointGate 下 admin 基线本恒通, 保持先例形状)。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (125, 120, '字段权限', 2, NULL, NULL, 'system:role:field-acl', 50, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 125);
