==== seed ====
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 'grid', 10, 0, 0),
    (1001, 1000, '客户', 1, 'customers', 'M02', 'menu:customers', 'users', 30, 0, 0)
ON CONFLICT (id) DO UPDATE SET perms = EXCLUDED.perms;
-- seed 有、迁移无的键(反例: 只落 seed 没双写迁移 → 生产 Flyway-only 到不了, 保存角色 SYS-0105)
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1002, 1001, '只落 seed 的点', 2, NULL, NULL, 'act:demo.seedonly', 0, 1, 0);
==== migrations ====
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 'grid', 10, 0, 0),
    (1001, 1000, '客户', 1, 'customers', 'M02', 'menu:customers', 'users', 30, 0, 0)
ON CONFLICT (id) DO NOTHING;
