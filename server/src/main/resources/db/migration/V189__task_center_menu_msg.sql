-- =====================================================================
-- V189__task_center_menu_msg.sql — 任务中心 (待办下发系统) 消息模板 + 路由 + 菜单权限树
--   * 六模板: 新任务 / 临期 / 截止后催办 / 完成通知 / 改期 / 撤回。
--     变量契约与 TaskNotifyTemplateSource 一一对应 (标题+正文占位符集合 = variables 声明集合)。
--     受众 = RECEIVERS (V189 同批新增受众解析器, 读 scope.receivers 收件人列表) ——
--     任务收件人是「这一条任务的目标人/发起人」, 按行现算, 不走角色/权限点解析。
--   * 跳转: site 六条全部 /tasks?focus={taskId} (消息中心点进去直达任务详情抽屉);
--     push 三条 (新任务/临期/截止后催办) 跳 app 待办页 /pages/todo/todo, 同 V81/V160 惯例。
--     {taskId} 是 values() 额外带出的键 (不入正文契约, 管理员改正文时也用不到它) ——
--     正文里没有任务编号可写, 深链参数因此只喂 jump_url 渲染。
--   * 菜单权限树 (免 id 插入, 照 V161/V166 先例, 取号前 setval 对齐):
--     menu:task (主业务 grp:G1 id=1000 下, path=tasks) / page:task / act:task.manage。
--     "全部任务" 视图 = 持 act:task.manage 才放行 (TaskQueryService 内 PointGate 动态判)。
--   * 载体: 全部非供应商角色追加 menu:task/page:task (发起任务对所有在职账号开放, 不设权限点);
--     admin 追加 act:task.manage (默认只有管理员能看全部任务, 别的角色在权限页发放)。
--     生产 Flyway-only 不灌 seed → 载体 UPDATE 在迁移里必须自带; seed 双写见 db/seed/auth.sql。
-- =====================================================================

-- ---------- 1. 六模板 ----------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('task_dispatch', '新任务', '新任务：{taskTitle}',
     '{initiatorName} 给你下发了一个任务「{taskTitle}」，期望完成时间 {dueText}。',
     '新任务：{taskTitle}',
     '{initiatorName} 给你下发了一个任务「{taskTitle}」，期望完成时间 {dueText}。',
     '["initiatorName","taskTitle","dueText"]', '变量契约: 任务下发 (dueText 未填截止日时为「未设置」)'),
    ('task_due_soon', '任务临期', '任务临期：{taskTitle}',
     '任务「{taskTitle}」的期望完成时间 {dueText} 即将到期，请及时处理。',
     '任务临期：{taskTitle}',
     '任务「{taskTitle}」的期望完成时间 {dueText} 即将到期，请及时处理。',
     '["taskTitle","dueText"]', '变量契约: 提醒规则命中 (截止前)'),
    ('task_overdue', '任务逾期催办', '任务逾期：{taskTitle}',
     '任务「{taskTitle}」的期望完成时间 {dueText} 已过，请尽快完成。',
     '任务逾期：{taskTitle}',
     '任务「{taskTitle}」的期望完成时间 {dueText} 已过，请尽快完成。',
     '["taskTitle","dueText"]', '变量契约: 提醒规则命中 (截止后)'),
    ('task_done', '任务已完成', '任务已完成：{taskTitle}',
     '{assigneeName} 已完成任务「{taskTitle}」{note}',
     '任务已完成：{taskTitle}',
     '{assigneeName} 已完成任务「{taskTitle}」{note}',
     '["assigneeName","taskTitle","note"]', '变量契约: 目标人完成 (note 无备注时为空串)'),
    ('task_reschedule', '任务改期', '任务改期：{taskTitle}',
     '任务「{taskTitle}」的期望完成时间调整为 {dueText}。',
     '任务改期：{taskTitle}',
     '任务「{taskTitle}」的期望完成时间调整为 {dueText}。',
     '["taskTitle","dueText"]', '变量契约: 发起人改期望完成时间'),
    ('task_retract', '任务已撤回', '任务已撤回：{taskTitle}',
     '{initiatorName} 撤回了任务「{taskTitle}」{reason}',
     '任务已撤回：{taskTitle}',
     '{initiatorName} 撤回了任务「{taskTitle}」{reason}',
     '["initiatorName","taskTitle","reason"]', '变量契约: 发起人撤回单条/整批 (reason 未填时为空串)');

-- ---------- 2. site 路由六条 (站内信) ----------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('task_dispatch',   'RECEIVERS', NULL, 'site', '/tasks?focus={taskId}', TRUE, '下发 → 目标人 (站内信直达任务详情)'),
    ('task_due_soon',   'RECEIVERS', NULL, 'site', '/tasks?focus={taskId}', TRUE, '临期 → 目标人'),
    ('task_overdue',    'RECEIVERS', NULL, 'site', '/tasks?focus={taskId}', TRUE, '截止后催办 → 目标人'),
    ('task_done',       'RECEIVERS', NULL, 'site', '/tasks?focus={taskId}', TRUE, '完成 → 发起人'),
    ('task_reschedule', 'RECEIVERS', NULL, 'site', '/tasks?focus={taskId}', TRUE, '改期 → 目标人'),
    ('task_retract',    'RECEIVERS', NULL, 'site', '/tasks?focus={taskId}', TRUE, '撤回 → 目标人');

-- ---------- 3. push 路由三条 (新任务/临期/截止后催办; 完成/改期/撤回只进站内信) ----------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('task_dispatch', 'RECEIVERS', NULL, 'push', '/pages/todo/todo', TRUE, '下发 → 目标人 (app 待办提醒)'),
    ('task_due_soon', 'RECEIVERS', NULL, 'push', '/pages/todo/todo', TRUE, '临期 → 目标人 (app 待办提醒)'),
    ('task_overdue',  'RECEIVERS', NULL, 'push', '/pages/todo/todo', TRUE, '截止后催办 → 目标人 (app 待办提醒)');

-- ---------- 4. 菜单权限树 (免 id, 挂主业务 grp:G1 id=1000) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1000, '任务中心', 1, 'tasks', 'task/index', 'menu:task', 'list', 110, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:task');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '任务中心页', 1, NULL, NULL, 'page:task', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:task'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:task');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, '查看全部任务', 2, NULL, NULL, 'act:task.manage', NULL, 0, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:task'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:task.manage');

-- admin 若依 perms 轨追加三行 (供 @perm.has / 权限页树勾选; 业务角色零预授权)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:task', 'page:task', 'act:task.manage')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 5. 载体点集 (幂等追加; 生产 Flyway-only 无载体行时命中 0 行 no-op) ----------
-- 5a) 全部非供应商角色: menu:task/page:task —— 发起任务对所有在职账号开放, 不设权限点。
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["menu:task", "page:task"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:task"]'::jsonb;

-- 5b) admin: act:task.manage (默认只有管理员能看全部任务, 别的角色在权限页逐人/逐角色发放)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["act:task.manage"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["act:task.manage"]'::jsonb;
