-- V66: 公司资料收回供应商授勾 (KB3 前置修正, 2026-10-19)。KB2/V65 按「全部普通角色」字面把
--   menu:kbfiles 授给了 2-12 含 supplier(4) —— 公司资料是内部资料, 供应商不给 (oa-src 先例
--   kbfiles 菜单「默认 8 个内部角色, 供应商不给」)。12 角色辨认: 仅 role 4 (supplier/供应商)
--   是外部角色, 2-3/5-12 (商务/项目经理/财务/三总监/总经办/员工/人事/项目助理/运营总监) 全内部
--   保持不动。V65 加法反向双轨收回, 各带守卫重放幂等 (照 V48 DELETE 先例):
--   ① sys_role_menu 删行 (喂写闸/@perm.has 的轨);
--   ② 载体 sys_field_data.points jsonb 回删 (点集载体轨, nav 的 menus 集认载体 menu: 去前缀)。
--   树节点 1226-1229 四行不动 (SNAPSHOT_POINTS=217 钉树节点总数, 不变); admin(1) 显式授四行不动
--   (PointGate 下 admin 基线恒通, 留痕口径照 V46/V54)。

DELETE FROM sys_role_menu WHERE role_id = 4 AND menu_id = 1226;

UPDATE sys_field_data SET data = jsonb_set(data, '{points}', (data->'points') - 'menu:kbfiles')
WHERE biz_object = 'sysadmin.role' AND biz_id = 4
  AND jsonb_typeof(data->'points') = 'array'
  AND data->'points' @> '["menu:kbfiles"]'::jsonb;
