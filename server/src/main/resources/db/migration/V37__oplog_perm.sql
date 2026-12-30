-- V37: 操作审计读权限点 (轮6 ③; GET /api/sys/op-log, 权限点仅授 admin)
--   @perm.has 无 admin 短路, 新点必须落 sys_menu + sys_role_menu 才有人能过;
--   无前端页面 (页面二期), 本行只承载功能点语义; id 350 = 现用上界 342 之后。

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (350, 0, '操作审计', 2, NULL, NULL, 'system:oplog:list', 90, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 350);
