-- V22: t2.7 合同菜单/权限点补遗 (V21 漏了菜单种子, 权限点 finance:contract / contract:edit 无法授权)
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (270, 0, '客户合同', 1, '/contract', 'contract/index', 'finance:contract', 25, 0, 0),
    (271, 270, '编辑合同', 2, NULL, NULL, 'contract:edit', 10, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 270), (1, 271),
    (2, 270), (2, 271),
    (7, 270), (7, 271);
