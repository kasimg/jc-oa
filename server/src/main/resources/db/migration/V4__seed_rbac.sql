-- =====================================================================
-- V4__seed_rbac.sql — RBAC 结构性种子 (scaffold-rbac T1.1, 工程细化 §11.4)
--   * DDL: sys_role 补 parent_id (BR-SYS-8 单级继承) / is_preset (预置不可删);
--          sys_menu_snapshot 菜单结构快照表 (BR-MENU-3, append-only)
--   * 种子: 10 预置角色 (BR-SYS-3) + 系统管理菜单树/权限点 (BR-MENU-1, 随功能开发同步维护)
--   * 管理员角色勾选全部系统管理权限点
--   * 管理员账号不进种子 (§11.4, 由 AdminBootstrapRunner 引导)
-- =====================================================================

-- ---------------------------------------------------------------------
-- 1. DDL 增量
-- ---------------------------------------------------------------------
ALTER TABLE sys_role ADD COLUMN parent_id BIGINT;
ALTER TABLE sys_role ADD COLUMN is_preset BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN sys_role.parent_id IS '父角色 (BR-SYS-8 单级继承, 仅自定义角色可声明; 预置恒空)';
COMMENT ON COLUMN sys_role.is_preset IS '预置角色: 不可删/不参与继承/显示名可编辑';

CREATE TABLE sys_menu_snapshot (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    action     VARCHAR(20)  NOT NULL,      -- create/update/disable/sort/delete(禁止发生则不出现)
    snapshot   JSONB        NOT NULL,      -- 全树结构快照 (BR-MENU-3 存档可回看)
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_menu_snapshot_time ON sys_menu_snapshot (created_at);
COMMENT ON TABLE sys_menu_snapshot IS '菜单结构快照留痕 (append-only, 永不 UPDATE/DELETE)';

-- ---------------------------------------------------------------------
-- 2. 预置角色 (BR-SYS-3: 商务/PM/供应商/财务/管理员/项目总监/商务总监/总经办/员工/人事)
-- ---------------------------------------------------------------------
INSERT INTO sys_role (id, name, role_key, order_num, data_scope, status, is_preset, remark)
OVERRIDING SYSTEM VALUE VALUES
    (1, '管理员',     'admin',             10, 1, 0, TRUE, '系统初始化预置角色'),
    (2, '商务',       'business',          20, 1, 0, TRUE, '系统初始化预置角色'),
    (3, 'PM',         'pm',                30, 1, 0, TRUE, '系统初始化预置角色'),
    (4, '供应商',     'supplier',          40, 5, 0, TRUE, '系统初始化预置角色 (SUP 自助)'),
    (5, '财务',       'finance',           50, 1, 0, TRUE, '系统初始化预置角色'),
    (6, '项目总监',   'project-director',  60, 1, 0, TRUE, '系统初始化预置角色'),
    (7, '商务总监',   'business-director', 70, 1, 0, TRUE, '系统初始化预置角色'),
    (8, '总经办',     'gm',                80, 1, 0, TRUE, '系统初始化预置角色'),
    (9, '员工',       'staff',             90, 5, 0, TRUE, '系统初始化预置角色'),
    (10, '人事',      'hr',               100, 1, 0, TRUE, '系统初始化预置角色');
SELECT setval(pg_get_serial_sequence('sys_role', 'id'), (SELECT MAX(id) FROM sys_role));

-- ---------------------------------------------------------------------
-- 3. 系统管理菜单树/权限点 (BR-MENU-1: 菜单树=权限功能点树; 按钮/页面级预置不开放增删改)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    -- 目录
    (100, 0,   '系统管理',   0, '/system',       NULL,                 NULL,                 10, 0, 0),
    -- 用户管理
    (110, 100, '用户管理',   1, '/system/user',  'system/user/index',  'system:user:list',   10, 0, 0),
    (111, 110, '新增用户',   2, NULL,            NULL,                 'system:user:create', 10, 0, 0),
    (112, 110, '编辑用户',   2, NULL,            NULL,                 'system:user:update', 20, 0, 0),
    (113, 110, '停启用用户', 2, NULL,            NULL,                 'system:user:toggle', 30, 0, 0),
    (114, 110, '重置密码',   2, NULL,            NULL,                 'system:user:reset-password', 40, 0, 0),
    -- 角色管理
    (120, 100, '角色管理',   1, '/system/role',  'system/role/index',  'system:role:list',   20, 0, 0),
    (121, 120, '新增角色',   2, NULL,            NULL,                 'system:role:create', 10, 0, 0),
    (122, 120, '编辑角色',   2, NULL,            NULL,                 'system:role:update', 20, 0, 0),
    (123, 120, '停用角色',   2, NULL,            NULL,                 'system:role:toggle', 30, 0, 0),
    (124, 120, '权限配置',   2, NULL,            NULL,                 'system:role:assign', 40, 0, 0),
    -- 菜单管理
    (130, 100, '菜单管理',   1, '/system/menu',  'system/menu/index',  'system:menu:list',   30, 0, 0),
    (131, 130, '编辑菜单',   2, NULL,            NULL,                 'system:menu:update', 10, 0, 0),
    (132, 130, '停用菜单',   2, NULL,            NULL,                 'system:menu:disable', 20, 0, 0),
    (133, 130, '菜单排序',   2, NULL,            NULL,                 'system:menu:sort',   30, 0, 0),
    -- 部门管理
    (140, 100, '部门管理',   1, '/system/dept',  'system/dept/index',  'system:dept:list',   40, 0, 0),
    (141, 140, '新增部门',   2, NULL,            NULL,                 'system:dept:create', 10, 0, 0),
    (142, 140, '编辑部门',   2, NULL,            NULL,                 'system:dept:update', 20, 0, 0),
    (143, 140, '停用部门',   2, NULL,            NULL,                 'system:dept:toggle', 30, 0, 0);
SELECT setval(pg_get_serial_sequence('sys_menu', 'id'), (SELECT MAX(id) FROM sys_menu));

-- ---------------------------------------------------------------------
-- 4. 管理员角色 → 全部系统管理权限点
-- ---------------------------------------------------------------------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 1, id FROM sys_menu;
