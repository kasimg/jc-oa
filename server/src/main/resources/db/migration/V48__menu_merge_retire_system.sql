-- V48: M2 菜单合一收口 —— 退役「系统配置」菜单子树 (定案: docs/归档/任务计划-平台治理-2026-10-16.md #1)
--   M1 (c3949cae/1bc49f7d) 已在 web 并成单菜单「系统管理」(/sysadmin), 本刀清 server 侧存量:
--   ① sys_menu 退役 4 行: 1211 menu:system(与 1218 menu:sysadmin 同父 1207 双入口) + 1212 page:system
--      (死键) + 1216 act:workflow(与 /flowdef 重复) + 1217 act:field(权限点落空) —— id 退役不复用;
--   ② 1213/1214/1215 (act:dict/act:channel/act:tag) 仍为活功能点 (SystemController 写闸 dict/channel
--      真消费), 并入 1219 page:sysadmin 名下; sys_role_menu 挂接行按 menu_id 不变, 无需动;
--   ③ sys_role_menu 清退役行挂接 (4 角色 1/7/8/12 各 4 行; 定案: 两菜单挂接完全同全集零差集, 无损);
--   ④ sys_field_data 角色载体同批等价 UPDATE (改权限纪律 = seed + 同批数据值 UPDATE):
--      剔死键 menu:system/page:system/act:workflow/act:field, 保序保留活点。
--   注: sys_role_menu「只增不删」约束的是运行期写路径, 本刀为计划内批准的治理 migration。

UPDATE sys_menu SET parent_id = 1219 WHERE id IN (1213, 1214, 1215) AND parent_id = 1212;

DELETE FROM sys_role_menu WHERE menu_id IN (1211, 1212, 1216, 1217);

DELETE FROM sys_menu WHERE id IN (1211, 1212, 1216, 1217);

UPDATE sys_field_data SET data = data - 'points' || jsonb_build_object('points', COALESCE((
    SELECT jsonb_agg(p ORDER BY ord) FROM jsonb_array_elements(data->'points') WITH ORDINALITY AS t(p, ord)
    WHERE p #>> '{}' NOT IN ('menu:system', 'page:system', 'act:workflow', 'act:field')
), '[]'::jsonb))
WHERE biz_object = 'sysadmin.role' AND biz_id IN (1, 7, 8, 12)
  AND data->'points' @> '["menu:system"]'::jsonb;
