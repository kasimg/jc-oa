-- =====================================================================
-- V167__flow_retire.sql — 刀B: flow 通用审批引擎整体退役 (唯一深度消费者资产
-- 五单已迁 approval, V166)。引擎写链十端点/五钩子/FlowHook SPI 代码同刀删除,
-- 本迁移收口权限面与数据面:
--   * sys_menu 退役 20 行: V14 旧审批中心 220~223 (flow:list/create/act/manage)
--     + V78 G5 树 flow 配置面 1191~1204 (flowtodo/flowform/flowtpl/flowdef/
--     flowagent 全族) + V79 act:flow:act 1232 —— id 退役不复用 (V48 先例);
--     保留 1190 组与 1205/1206 (/flowrec 历史审批记录只读入口, 读轨 flowTypes/
--     flowInsts 两键照发)。
--   * sys_role_menu 清退役行挂接; sys_field_data 角色载体 points 剔 19 死键
--     (与 seed/auth.sql 同批等价改, 改权限纪律 = seed + 同批数据值 UPDATE)。
--   * flow 四表只读钉: 引擎写端点已删 = 服务端无写路径 (V135/V150 先例口径),
--     表 COMMENT 钉「历史只读」, 数据保留供 /flowrec 历史查询。
-- =====================================================================

-- ① 菜单行退役 (挂接先清; DELETE 天然幂等)
DELETE FROM sys_role_menu WHERE menu_id IN (220, 221, 222, 223, 1191, 1192, 1193, 1194, 1195, 1196, 1197, 1198, 1199, 1200, 1201, 1202, 1203, 1204, 1232);

DELETE FROM sys_menu WHERE id IN (220, 221, 222, 223, 1191, 1192, 1193, 1194, 1195, 1196, 1197, 1198, 1199, 1200, 1201, 1202, 1203, 1204, 1232);

-- ② 角色载体 points 剔死键 (保序; 不含死键的行不动)
UPDATE sys_field_data SET data = data - 'points' || jsonb_build_object('points', COALESCE((
    SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points') WITH ORDINALITY AS t(p, ord)
    WHERE p #>> '{}' NOT IN ('flow:list', 'flow:create', 'flow:act', 'flow:manage',
                             'menu:flowtodo', 'page:flowtodo', 'menu:flowform', 'page:flowform',
                             'act:flow.apply', 'act:flow.form', 'menu:flowtpl', 'page:flowtpl',
                             'menu:flowdef', 'page:flowdef', 'act:flow.def', 'menu:flowagent',
                             'page:flowagent', 'act:flow.agent.any', 'act:flow:act')
), '[]'::jsonb))
WHERE biz_object = 'sysadmin.role'
  AND data->'points' ?| array['flow:list', 'flow:create', 'flow:act', 'flow:manage',
                              'menu:flowtodo', 'page:flowtodo', 'menu:flowform', 'page:flowform',
                              'act:flow.apply', 'act:flow.form', 'menu:flowtpl', 'page:flowtpl',
                              'menu:flowdef', 'page:flowdef', 'act:flow.def', 'menu:flowagent',
                              'page:flowagent', 'act:flow.agent.any', 'act:flow:act'];

-- ③ 四表只读钉 (历史数据保留: /flowrec 经 GET /api/flowInsts|flowTypes 只读消费)
COMMENT ON TABLE flow_form IS 'flow 通用流程表单定义 (V14) — V167 引擎退役, 历史只读 (/flowrec)';
COMMENT ON TABLE flow_def IS 'flow 流程定义版本链 (V14/V49) — V167 引擎退役, 历史只读';
COMMENT ON TABLE flow_instance IS 'flow 审批实例 (V14, data 表单快照) — V167 引擎退役, 历史只读';
COMMENT ON TABLE flow_record IS 'flow 审批留痕 (V14, action 0~4) — V167 引擎退役, 历史只读';
