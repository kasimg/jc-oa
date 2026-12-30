-- =====================================================================
-- V274__demand_seed.sql — 需求管理域种子: 分类字典 + 菜单权限树 + 消息模板/路由
--   * 字典 demandCat: 默认/故障修复/功能新增/数据导出/咨询/其他 (label=value=中文,
--     CT4「单据认名称」口径; 「默认」行 is_default=TRUE = 提交缺省分类)。
--   * 菜单权限树 (免 id 插入, 照 V189 先例, 取号前 setval 对齐):
--     menu:demand (主业务 grp:G1 id=1000 下, path=demand) / page:demand /
--     act:demand.use (提交/编辑/撤回/留言/退回/验收) / act:demand.handle (受理/驳回/完成) /
--     act:demand.manage (改派/强制完成/代录/导出, 默认只授 admin)。
--     侧栏「个人中心」分组由 web menus.ts 静态清单决定 (V189 任务中心同款), 菜单行 parent = grp:G1。
--   * 载体: 全部非供应商角色追加 menu:demand/page:demand/act:demand.use/act:demand.handle
--     (提交与受理对所有在职账号开放); admin 追加 act:demand.manage。
--     生产 Flyway-only 不灌 seed → 载体 UPDATE 在迁移里必须自带; seed 双写见 db/seed/auth.sql。
--   * 消息模板 8 条 + 站内信路由 8 条 (submitted/accepted/rejected/finished/verified/returned/
--     reassigned/commented): 变量白名单 {code,title,submitter,handler,reason,commenter},
--     标题+正文占位符集合 = variables 声明集合 (NotifyWriteService 契约校验同源);
--     jump_url = /demand/{demandId} (demandId 只喂路由渲染, 不入正文契约, 照 V189 {taskId} 先例)。
--     受众一律 RECEIVERS (事件方现算收件人: 提交人/受理人/评论对方, 不走角色或权限点解析;
--     通道只 site —— 本域不上 App, 无 push 路由)。
-- =====================================================================

-- ---------- 1. 分类字典 ----------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark) VALUES
    ('需求分类', 'demandCat', 0, '需求提交/筛选用分类 (六项初始集, 字典管理可增删; is_default=默认)');

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, is_default) VALUES
    ('demandCat', '默认', '默认', 10, TRUE),
    ('demandCat', '故障修复', '故障修复', 20, FALSE),
    ('demandCat', '功能新增', '功能新增', 30, FALSE),
    ('demandCat', '数据导出', '数据导出', 40, FALSE),
    ('demandCat', '咨询', '咨询', 50, FALSE),
    ('demandCat', '其他', '其他', 60, FALSE);

-- ---------- 2. 菜单权限树 (免 id, 挂主业务 grp:G1 id=1000; 照 V189/V203 形) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT 1000, '需求管理', 1, 'demand', 'demand/index', 'menu:demand', 'target', 130, 0, 0
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:demand');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '需求管理页', 1, NULL, NULL, 'page:demand', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:demand'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:demand');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT p.id, v.name, 2, NULL, NULL, v.perms, NULL, v.order_num, 1, 0
  FROM sys_menu p,
       (VALUES ('提交与验收需求', 'act:demand.use', 10),
               ('受理与处理需求', 'act:demand.handle', 20),
               ('需求管理与导出', 'act:demand.manage', 30)) AS v(name, perms, order_num)
 WHERE p.perms = 'page:demand'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

-- admin 若依 perms 轨追加五行 (供 @perm.has / 权限页树勾选; 业务角色零预授权)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:demand', 'page:demand', 'act:demand.use', 'act:demand.handle', 'act:demand.manage')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 3. 载体点集 (幂等追加; 生产 Flyway-only 无载体行时命中 0 行 no-op) ----------
-- 3a) 全部非供应商角色: menu:demand/page:demand/act:demand.use/act:demand.handle —— 提交与受理全员开放
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}',
         data->'points' || '["menu:demand", "page:demand", "act:demand.use", "act:demand.handle"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND COALESCE(data->>'base', '') <> 'supplier'
   AND NOT data->'points' @> '["menu:demand"]'::jsonb;

-- 3b) admin: act:demand.manage (默认只有管理员能改派/强制完成/代录/导出, 别的角色在权限页发放)
UPDATE sys_field_data
   SET data = jsonb_set(data, '{points}', data->'points' || '["act:demand.manage"]'::jsonb, TRUE)
 WHERE biz_object = 'sysadmin.role'
   AND jsonb_typeof(data->'points') = 'array'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'admin' AND deleted = FALSE)
   AND NOT data->'points' @> '["act:demand.manage"]'::jsonb;

-- ---------- 4. 八模板 (变量契约与后续 DemandNotifyTemplateSource 一一对应) ----------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('demand_submitted', '新需求提交', '新需求：{title}',
     '{submitter} 提交了需求「{title}」（{code}），请及时受理。',
     '新需求：{title}',
     '{submitter} 提交了需求「{title}」（{code}），请及时受理。',
     '["code","title","submitter"]', '变量契约: 提交 → 受理人 (demandId 只喂 jump_url)'),
    ('demand_accepted', '需求已受理', '需求已受理：{title}',
     '{handler} 已受理需求「{title}」（{code}），正在处理中。',
     '需求已受理：{title}',
     '{handler} 已受理需求「{title}」（{code}），正在处理中。',
     '["code","title","handler"]', '变量契约: 受理 (0→1) → 提交人'),
    ('demand_rejected', '需求已驳回', '需求已驳回：{title}',
     '{handler} 驳回了需求「{title}」（{code}），原因：{reason}',
     '需求已驳回：{title}',
     '{handler} 驳回了需求「{title}」（{code}），原因：{reason}',
     '["code","title","handler","reason"]', '变量契约: 驳回 (0→4) → 提交人 (reason 必填)'),
    ('demand_finished', '需求待验收', '需求待验收：{title}',
     '{handler} 已完成需求「{title}」（{code}），请及时验收。',
     '需求待验收：{title}',
     '{handler} 已完成需求「{title}」（{code}），请及时验收。',
     '["code","title","handler"]', '变量契约: 完成 (1→2) → 提交人 (工作量/处理说明在详情看)'),
    ('demand_verified', '需求已验收', '需求已验收：{title}',
     '{submitter} 已验收通过需求「{title}」（{code}）。',
     '需求已验收：{title}',
     '{submitter} 已验收通过需求「{title}」（{code}）。',
     '["code","title","submitter"]', '变量契约: 验收通过 (2→3) → 受理人'),
    ('demand_returned', '需求被退回', '需求被退回：{title}',
     '{submitter} 退回了需求「{title}」（{code}），原因：{reason}',
     '需求被退回：{title}',
     '{submitter} 退回了需求「{title}」（{code}），原因：{reason}',
     '["code","title","submitter","reason"]', '变量契约: 验收退回 (2→1) → 受理人 (reason 必填)'),
    ('demand_reassigned', '需求已改派', '需求已改派：{title}',
     '{submitter} 的需求「{title}」（{code}）已指派你处理，请及时受理。',
     '需求已改派：{title}',
     '{submitter} 的需求「{title}」（{code}）已指派你处理，请及时受理。',
     '["code","title","submitter"]', '变量契约: 待受理期 admin 改派 → 新受理人'),
    ('demand_commented', '需求新留言', '需求留言：{title}',
     '{commenter} 在需求「{title}」（{code}）中留言，请查看。',
     '需求留言：{title}',
     '{commenter} 在需求「{title}」（{code}）中留言，请查看。',
     '["code","title","commenter"]', '变量契约: 新留言 → 对方 (提交人↔受理人, 详情看原文)');

-- ---------- 5. 站内信八路由 (jump_url /demand/{demandId}; 受众 RECEIVERS 由事件方现算) ----------
INSERT INTO sys_msg_route (template_key, audience_code, audience_param, channel, jump_url, enabled, remark) VALUES
    ('demand_submitted',  'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '提交 → 受理人 (站内信直达详情)'),
    ('demand_accepted',   'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '受理 → 提交人'),
    ('demand_rejected',   'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '驳回 → 提交人'),
    ('demand_finished',   'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '完成 → 提交人'),
    ('demand_verified',   'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '验收通过 → 受理人'),
    ('demand_returned',   'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '验收退回 → 受理人'),
    ('demand_reassigned', 'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '改派 → 新受理人'),
    ('demand_commented',  'RECEIVERS', NULL, 'site', '/demand/{demandId}', TRUE, '新留言 → 对方');