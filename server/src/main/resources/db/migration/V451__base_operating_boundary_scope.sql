-- =====================================================================
-- V451__base_operating_boundary_scope.sql — 基地经营组织边界开关、访问范围与 6 组权限 (ticket 01)
--   * base_info.operating_enabled: 独立「启用基地经营核算」开关（默认 FALSE，未开启老基地维持原状）
--   * base_user_scope / base_user_scope_item: 总部兼管账号基地访问范围授权
--     （DEFAULT=仅所属基地 / SPECIFIED=指定基地 / ALL=全部启用基地；独立于人事数据域）
--   * sys_menu / sys_role_menu / sys_field_data: 一级菜单「基地经营」与 6 组粗粒度功能权限
--     （默认仅授 admin，权限页按需分配；与 server/db/seed/auth.sql §40 双写同值）
-- =====================================================================

-- ---------- 1. 基地主档独立「启用基地经营核算」开关 ----------
ALTER TABLE base_info
    ADD COLUMN IF NOT EXISTS operating_enabled BOOLEAN NOT NULL DEFAULT FALSE;

COMMENT ON COLUMN base_info.operating_enabled IS
    '启用基地经营核算开关（默认关闭；开启须一对一绑定边界组织节点且满足三互斥）';

-- ---------- 2. 账号基地访问范围授权 ----------
CREATE TABLE IF NOT EXISTS base_user_scope (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by BIGINT,
    created_at TIMESTAMP,
    updated_by BIGINT,
    updated_at TIMESTAMP,
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    user_id    BIGINT      NOT NULL,
    scope_mode VARCHAR(20) NOT NULL DEFAULT 'DEFAULT',
    CONSTRAINT base_user_scope_mode_check CHECK (scope_mode IN ('DEFAULT', 'SPECIFIED', 'ALL'))
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_base_user_scope_user
    ON base_user_scope (user_id) WHERE deleted = FALSE;
COMMENT ON TABLE base_user_scope IS
    '账号基地访问范围授权（DEFAULT=默认仅所属基地 / SPECIFIED=指定基地 / ALL=全部启用基地）';

CREATE TABLE IF NOT EXISTS base_user_scope_item (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by BIGINT,
    created_at TIMESTAMP,
    updated_by BIGINT,
    updated_at TIMESTAMP,
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    user_id    BIGINT  NOT NULL,
    base_id    BIGINT  NOT NULL
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_base_user_scope_item
    ON base_user_scope_item (user_id, base_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_user_scope_item_user
    ON base_user_scope_item (user_id);
COMMENT ON TABLE base_user_scope_item IS
    '账号基地访问范围指定基地明细（scope_mode=SPECIFIED 时生效）';

-- ---------- 3. 一级菜单「基地经营」与 6 组粗粒度功能权限（V48 双写同 auth.sql §40） ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '基地经营', 1, 'base-operating', 'base-operating/index', 'menu:base-operating', 'building-2', 125, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:base-operating');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '基地经营页', 1, NULL, NULL, 'page:base-operating', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:base-operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:base-operating');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, v.name, 2, v.perms, v.ord, 1, 0
  FROM sys_menu p,
       (VALUES
           ('基地经营查看与导出（不含逐人工资）', 'act:baseoperating.view', 11),
           ('基地任务与内部结算维护', 'act:baseoperating.task', 12),
           ('基地支出与经营微调维护', 'act:baseoperating.expense', 13),
           ('基地支出付款登记', 'act:baseoperating.payment', 14),
           ('基地薪酬核算', 'act:baseoperating.payroll', 15),
           ('基地薪酬发放确认', 'act:baseoperating.payconfirm', 16)
       ) AS v(name, perms, ord)
 WHERE p.perms = 'page:base-operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN (
       'menu:base-operating', 'page:base-operating',
       'act:baseoperating.view', 'act:baseoperating.task',
       'act:baseoperating.expense', 'act:baseoperating.payment',
       'act:baseoperating.payroll', 'act:baseoperating.payconfirm'
   )
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(
                 '["menu:base-operating", "page:base-operating", "act:baseoperating.view", "act:baseoperating.task", "act:baseoperating.expense", "act:baseoperating.payment", "act:baseoperating.payroll", "act:baseoperating.payconfirm"]'::jsonb
               ) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key = 'admin'
   AND jsonb_typeof(f.data->'points') = 'array';
