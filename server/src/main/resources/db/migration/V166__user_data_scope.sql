-- =====================================================================
-- V166__user_data_scope.sql — 组织数据域载体 (permission-governance §12.1, 方案 D)
--   * sys_user.data_scope: 账号档位 (若依枚举语义)
--     1=全部(默认, 零行为变化) / 2=手动清单(sys_user_scope_node 并集) / 3=本部门 /
--     4=本部门及以下 / 5=仅个人(行归属员工=自己) / 6=所在分公司子树
--     —— 角色侧 sys_role.data_scope 与 sys_role_dept 继续沉睡不动 (组织域与角色正交)
--   * sys_user_scope_node: 手动清单勾选节点 (形态对齐 sys_role_dept: append-only,
--     删改=物理删重写, 无软删列)
--   * 只做 schema 不动数据: 存量账号落默认 1 = 全部 (等价现行为); 演示账号配档走
--     seed auth.sql (dev 库), 生产上线后由 admin 经配置端点逐账号手配
-- =====================================================================

ALTER TABLE sys_user
    ADD COLUMN data_scope SMALLINT NOT NULL DEFAULT 1;

COMMENT ON COLUMN sys_user.data_scope IS
    '组织数据域档位: 1全部 2手动清单(sys_user_scope_node) 3本部门 4本部门及以下 5仅个人 6所在分公司子树 (permission-governance §12)';

CREATE TABLE sys_user_scope_node (
    id         BIGSERIAL PRIMARY KEY,
    user_id    BIGINT       NOT NULL,
    dept_id    BIGINT       NOT NULL,
    created_by VARCHAR(50),
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    CONSTRAINT uk_sys_user_scope_node UNIQUE (user_id, dept_id)
);

CREATE INDEX idx_sys_user_scope_node_user ON sys_user_scope_node (user_id);

COMMENT ON TABLE sys_user_scope_node IS
    '账号组织数据域手动清单 (data_scope=2 时生效): 勾选组织节点, 可见集 = 各节点子树并集';

COMMENT ON COLUMN sys_user_scope_node.dept_id IS '勾选的组织节点 (hros_department.id, 含其子树)';

-- =====================================================================
-- 功能点目录 (V48 双写纪律: 本段与 seed auth.sql §3 追加块同键同值, 免 id NOT EXISTS 形态)
--   act:sysadmin.datascope 挂 page:sysadmin (1219) 下; 授 admin (sys_role_menu 追加轨)
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT MAX(id) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '账号数据域配置', 2, NULL, NULL, 'act:sysadmin.datascope', NULL, 0, 1, 0
  FROM sys_menu p WHERE p.perms = 'page:sysadmin'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:sysadmin.datascope');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND m.perms = 'act:sysadmin.datascope'
   AND NOT EXISTS (SELECT 1 FROM sys_role_menu rm WHERE rm.role_id = r.id AND rm.menu_id = m.id);
