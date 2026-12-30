-- =====================================================================
-- V475__base_daily_web_entry.sql — Web 端「任务量填报」一级菜单与基地经营任务量结通知
--   * 菜单权限树: menu:base-daily (个人中心静态分组; 落库挂 grp:G1 照 V189/V274/V451 先例)
--     + page:base-daily; 默认授予全部非供应商角色 (全员默认可见, 写口走当事人业务闸)。
--   * 通知模板: base_op_settle (基地经营任务量结, 按本人产量逐人发送, 不泄露他人产量或全员合计),
--     站内信直达 /base-daily?ym={ym}&taskId={taskId}。
--   * 与 server/db/seed/auth.sql §41 幂等双写同值。
-- =====================================================================

-- ---------- 1. 菜单权限树与非供应商角色默认授权 ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '任务量填报', 1, 'base-daily', 'base-daily/index', 'menu:base-daily', 'calendar-check', 126, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:base-daily');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '任务量填报页', 1, NULL, NULL, 'page:base-daily', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:base-daily'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:base-daily');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.deleted = FALSE
   AND r.role_key <> 'supplier'
   AND m.perms IN ('menu:base-daily', 'page:base-daily')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         f.data->'points' || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text('["menu:base-daily", "page:base-daily"]'::jsonb) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
 WHERE f.biz_object = 'sysadmin.role'
   AND jsonb_typeof(f.data->'points') = 'array'
   AND COALESCE(f.data->>'base', '') <> 'supplier';

-- ---------- 2. 基地经营任务量结站内信模板与路由 ----------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark)
SELECT 'base_op_settle', '基地经营任务量结', '任务量已量结：{taskTitle}（{ym}）',
       '「{taskTitle}」{ym} 第 {versionNo} 版任务量已量结，您本月确认产量 {myQty}。请在「任务量填报」核对本人逐日明细；如有异议请联系任务负责人。',
       '任务量已量结：{taskTitle}（{ym}）',
       '「{taskTitle}」{ym} 第 {versionNo} 版任务量已量结，您本月确认产量 {myQty}。请在「任务量填报」核对本人逐日明细；如有异议请联系任务负责人。',
       '["taskTitle","ym","versionNo","myQty"]'::jsonb,
       '变量契约: 基地经营任务量结 (含解锁重结; 逐人发送本人产量, 不透出他人产量或全员合计)'
 WHERE NOT EXISTS (SELECT 1 FROM sys_msg_template WHERE msg_type = 'base_op_settle');

INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark)
SELECT 'base_op_settle', 'RECEIVERS', NULL, 'site', '/base-daily?ym={ym}&taskId={taskId}', TRUE,
       '基地经营任务量结 → 当月参与成员 (站内信直达任务量填报)'
 WHERE NOT EXISTS (
     SELECT 1 FROM sys_msg_route WHERE template_key = 'base_op_settle' AND channel = 'site'
 );
