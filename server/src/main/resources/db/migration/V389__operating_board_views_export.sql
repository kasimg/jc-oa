-- =====================================================================
-- V389__operating_board_views_export__operating_board_views_export.sql — 经营看板个人视图与导出权限 (ticket 09)
--   * operating_saved_view: 个人常用视图 (按 user_id 隔离, 名称同用户唯一, JSONB 筛选, 逻辑删).
--   * 新增写点 act:operating.view (保存/重命名/删除个人视图) 与 act:operating.export (导出当前视图):
--     挂 page:operating; 视图点授全部内部角色, 导出点授 admin/business/finance/pdirector/bdirector/gm/odirector;
--     sys_field_data points 同批追加 (权威轨) + sys_role_menu 双轨; supplier 不授.
--   * 新增读键 operatingSavedViews 由 @PolicyKey 声明, 权限策略由 GenPermissionPolicy 生成.
--   * 与 server/db/seed/auth.sql 尾部 §37 同值 (V48 双写纪律), 重放幂等.
-- =====================================================================

CREATE TABLE IF NOT EXISTS operating_saved_view (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    user_id      BIGINT       NOT NULL,
    name         VARCHAR(80)  NOT NULL,
    filters_json JSONB        NOT NULL DEFAULT '{}'::jsonb,
    created_by   BIGINT,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX IF NOT EXISTS uk_operating_saved_view_user_name
    ON operating_saved_view (user_id, name) WHERE deleted = FALSE;
COMMENT ON TABLE operating_saved_view IS '经营看板个人常用视图 (按会话用户隔离; JSONB 保存筛选组合)';
COMMENT ON COLUMN operating_saved_view.filters_json IS '筛选条件键值 JSON (与经营看板查询串同源)';

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '新增或维护个人经营看板视图', 2, 'act:operating.view', 11, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:operating.view');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '导出当前经营看板视图', 2, 'act:operating.export', 12, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:operating'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:operating.export');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.id IN (1, 2, 3, 5, 6, 7, 8, 9, 10, 11, 12) AND r.deleted = FALSE
   AND m.perms = 'act:operating.view'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:operating.export'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:operating.view"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND COALESCE(r.role_key, '') <> 'supplier'
   AND COALESCE(f.data->>'base', '') <> 'supplier'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:operating.view"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}', (f.data->'points') || '["act:operating.export"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:operating.export"]'::jsonb;
