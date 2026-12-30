-- V27: 个人中心菜单 (t2.11, /mine 全员页面 — 无权限点, perms NULL; 顶栏下拉同步入口)
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (310, 0, '个人中心', 1, '/mine', 'mine/index', NULL, 90, 0, 0);
