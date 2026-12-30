-- V28: 进度看板菜单 (t2.12, /board 全员页面 — 不含金额, 收支在 /finance/board 由 finance:board 管控)
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (320, 0, '进度看板', 1, '/board', 'board/index', NULL, 12, 0, 0);
