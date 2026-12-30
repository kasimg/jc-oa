==== seed ====
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 'grid', 10, 0, 0),
    (1001, 1000, '客户', 1, 'customers', 'M02', 'menu:customers', 'users', 30, 0, 0)
ON CONFLICT (id) DO UPDATE SET perms = EXCLUDED.perms;
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1002, 1001, '新建客户', 2, NULL, NULL, 'act:customer.edit', 0, 1, 0);
==== migrations ====
-- 老式 INSERT(无 OVERRIDING)+ 若依风格键(须被前缀过滤排除)+ 退役 DELETE 扣减
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
VALUES
    (100, 0, '系统管理', 0, '/system', NULL, NULL, 10, 0, 0),
    (110, 100, '用户管理', 1, '/system/user', 'system/user/index', 'system:user:list', 10, 0, 0),
    (1000, 0, '主业务', 0, '', 'G1', 'grp:G1', 10, 0, 0),
    (1001, 1000, '客户', 1, 'customers', 'M02', 'menu:customers', 30, 0, 0),
    (1002, 1001, '新建客户', 2, NULL, NULL, 'act:customer.edit', 0, 1, 0),
    (1003, 1001, '临时点', 2, NULL, NULL, 'act:demo.tmp', 0, 1, 0);
DELETE FROM sys_menu WHERE id IN (1003);
-- V78/V79 风格: OVERRIDING SYSTEM VALUE VALUES
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (1002, 1001, '新建客户（改名）', 2, NULL, NULL, 'act:customer.edit', NULL, 0, 1, 0)
ON CONFLICT (id) DO NOTHING;
