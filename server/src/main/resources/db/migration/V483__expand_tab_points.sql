-- =====================================================================
-- V483__expand_tab_points.sql — 扩展阶段页签权限点与显式查看/全量点 (ADR 0027, 工单 02)
--   * 8 个新增页签权限点:
--       客户: act:customer.tab.biz / act:customer.tab.all (挂 page:customers)
--       合同: act:contract.tab.owner / act:contract.tab.all (挂 page:contracts)
--       结算单: act:settle.bill.biz / act:settle.bill.all (挂 page:settle)
--       报销: act:reim.tab.mine / act:reim.tab.all (挂 page:reim)
--   * 4 个原非供应商 denyBases 读键显式点 (customers 已由上方页签点覆盖):
--       act:customer.map.view (page:customers)
--       act:inquiry.view (page:inquiry)
--       act:pricingHistory.all (page:pricingHistory)
--       act:settle.balance.view (page:settle)
--   * 3 个原写死 readRoles 读键显式查看点 (覆盖 6 键):
--       act:asset.view (page:assets, 覆盖 assetItems/Logs/Repairs/Warn)
--       act:coacct.view (page:coacct, 覆盖 coAccounts)
--       act:bank.view (page:bank, 覆盖 bankFlows)
--   * 默认授予严格对齐 docs/当前权限与数据行范围基线.md, 双轨 (sys_role_menu + sys_field_data.points) 幂等追加;
--     本迁移属扩展 (Expand) 阶段, 不修改 ReadGate / permission-policy 现行裁行逻辑。
--   * 与 server/db/seed/auth.sql §42 双写同值。
-- =====================================================================

SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

-- ---------- 1. 15 个新增 act 权限点 ----------
INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, v.name, 2, v.perms, v.ord, 1, 0
  FROM (VALUES
      ('page:customers', '客户页签：我负责的（商务）', 'act:customer.tab.biz', 210),
      ('page:customers', '客户页签：全部', 'act:customer.tab.all', 211),
      ('page:customers', '客户名称映射查看', 'act:customer.map.view', 212),
      ('page:contracts', '合同页签：我负责的', 'act:contract.tab.owner', 210),
      ('page:contracts', '合同页签：全部', 'act:contract.tab.all', 211),
      ('page:settle', '结算单页签：我负责的（商务）', 'act:settle.bill.biz', 226),
      ('page:settle', '结算单页签：全部', 'act:settle.bill.all', 227),
      ('page:settle', '供应商结算余额查看', 'act:settle.balance.view', 228),
      ('page:reim', '报销页签：我发起的', 'act:reim.tab.mine', 210),
      ('page:reim', '报销页签：全部', 'act:reim.tab.all', 211),
      ('page:inquiry', '询报价记录查看', 'act:inquiry.view', 210),
      ('page:pricingHistory', '历史计价台账：全部', 'act:pricingHistory.all', 210),
      ('page:assets', '固定资产台账/流转/维修/预警查看', 'act:asset.view', 210),
      ('page:coacct', '公司账户查看', 'act:coacct.view', 210),
      ('page:bank', '银行流水查看', 'act:bank.view', 210)
  ) AS v(parent_perms, name, perms, ord)
  JOIN sys_menu p ON p.perms = v.parent_perms
 WHERE NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = v.perms);

-- ---------- 2. sys_role_menu 粗粒度索引轨 ----------
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r
  JOIN (VALUES
      -- 客户页签：biz (admin/business/bdirector)
      ('admin', 'act:customer.tab.biz'), ('business', 'act:customer.tab.biz'), ('bdirector', 'act:customer.tab.biz'),
      -- 客户页签：all + custMap 查看 (非 employee/pm/supplier 的 8 内部角色)
      ('admin', 'act:customer.tab.all'), ('gm', 'act:customer.tab.all'), ('bdirector', 'act:customer.tab.all'),
      ('pdirector', 'act:customer.tab.all'), ('odirector', 'act:customer.tab.all'), ('business', 'act:customer.tab.all'),
      ('finance', 'act:customer.tab.all'), ('hr', 'act:customer.tab.all'),
      ('admin', 'act:customer.map.view'), ('gm', 'act:customer.map.view'), ('bdirector', 'act:customer.map.view'),
      ('pdirector', 'act:customer.map.view'), ('odirector', 'act:customer.map.view'), ('business', 'act:customer.map.view'),
      ('finance', 'act:customer.map.view'), ('hr', 'act:customer.map.view'),
      -- 合同页签：owner (admin/business/bdirector/pm/pa/employee)
      ('admin', 'act:contract.tab.owner'), ('business', 'act:contract.tab.owner'), ('bdirector', 'act:contract.tab.owner'),
      ('pm', 'act:contract.tab.owner'), ('pa', 'act:contract.tab.owner'), ('employee', 'act:contract.tab.owner'),
      -- 合同页签：all (8 all 角色)
      ('admin', 'act:contract.tab.all'), ('gm', 'act:contract.tab.all'), ('bdirector', 'act:contract.tab.all'),
      ('pdirector', 'act:contract.tab.all'), ('odirector', 'act:contract.tab.all'), ('business', 'act:contract.tab.all'),
      ('finance', 'act:contract.tab.all'), ('hr', 'act:contract.tab.all'),
      -- 结算单页签：biz (admin/business/bdirector)
      ('admin', 'act:settle.bill.biz'), ('business', 'act:settle.bill.biz'), ('bdirector', 'act:settle.bill.biz'),
      -- 结算单页签：all (8 all 角色)
      ('admin', 'act:settle.bill.all'), ('gm', 'act:settle.bill.all'), ('bdirector', 'act:settle.bill.all'),
      ('pdirector', 'act:settle.bill.all'), ('odirector', 'act:settle.bill.all'), ('business', 'act:settle.bill.all'),
      ('finance', 'act:settle.bill.all'), ('hr', 'act:settle.bill.all'),
      -- 供应商结算余额查看 (非 employee/pm/hr/supplier 的 7 内部角色)
      ('admin', 'act:settle.balance.view'), ('gm', 'act:settle.balance.view'), ('bdirector', 'act:settle.balance.view'),
      ('pdirector', 'act:settle.balance.view'), ('odirector', 'act:settle.balance.view'), ('business', 'act:settle.balance.view'),
      ('finance', 'act:settle.balance.view'),
      -- 报销页签：mine (11 内部角色)
      ('admin', 'act:reim.tab.mine'), ('gm', 'act:reim.tab.mine'), ('bdirector', 'act:reim.tab.mine'),
      ('pdirector', 'act:reim.tab.mine'), ('odirector', 'act:reim.tab.mine'), ('business', 'act:reim.tab.mine'),
      ('finance', 'act:reim.tab.mine'), ('hr', 'act:reim.tab.mine'),
      ('pm', 'act:reim.tab.mine'), ('pa', 'act:reim.tab.mine'), ('employee', 'act:reim.tab.mine'),
      -- 报销页签：all (8 all 角色)
      ('admin', 'act:reim.tab.all'), ('gm', 'act:reim.tab.all'), ('bdirector', 'act:reim.tab.all'),
      ('pdirector', 'act:reim.tab.all'), ('odirector', 'act:reim.tab.all'), ('business', 'act:reim.tab.all'),
      ('finance', 'act:reim.tab.all'), ('hr', 'act:reim.tab.all'),
      -- 询报价记录查看 (非 employee/pm/supplier/hr 的 7 内部角色)
      ('admin', 'act:inquiry.view'), ('gm', 'act:inquiry.view'), ('bdirector', 'act:inquiry.view'),
      ('pdirector', 'act:inquiry.view'), ('odirector', 'act:inquiry.view'), ('business', 'act:inquiry.view'),
      ('finance', 'act:inquiry.view'),
      -- 历史计价台账全部 (非 employee/pm/supplier/hr 的 7 内部角色)
      ('admin', 'act:pricingHistory.all'), ('gm', 'act:pricingHistory.all'), ('bdirector', 'act:pricingHistory.all'),
      ('pdirector', 'act:pricingHistory.all'), ('odirector', 'act:pricingHistory.all'), ('business', 'act:pricingHistory.all'),
      ('finance', 'act:pricingHistory.all'),
      -- 固定资产台账/流转/维修/预警查看 (原 readRoles)
      ('admin', 'act:asset.view'), ('gm', 'act:asset.view'), ('bdirector', 'act:asset.view'),
      ('odirector', 'act:asset.view'), ('pdirector', 'act:asset.view'), ('hr', 'act:asset.view'),
      ('assetadmin', 'act:asset.view'),
      -- 公司账户与银行流水查看 (原 readRoles)
      ('finance', 'act:coacct.view'), ('admin', 'act:coacct.view'), ('bdirector', 'act:coacct.view'),
      ('gm', 'act:coacct.view'), ('odirector', 'act:coacct.view'),
      ('finance', 'act:bank.view'), ('admin', 'act:bank.view'), ('bdirector', 'act:bank.view'),
      ('gm', 'act:bank.view'), ('odirector', 'act:bank.view')
  ) AS g(role_key, perms) ON r.role_key = g.role_key AND r.deleted = FALSE
  JOIN sys_menu m ON m.perms = g.perms
 ON CONFLICT (role_id, menu_id) DO NOTHING;

-- ---------- 3. sys_field_data 载体 points 权威轨 (按元素差集幂等追加) ----------
UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
         (f.data->'points') || COALESCE((
             SELECT jsonb_agg(v.k)
               FROM jsonb_array_elements_text(g.points) AS v(k)
              WHERE NOT f.data->'points' @> jsonb_build_array(v.k)
         ), '[]'::jsonb), TRUE)
  FROM sys_role r,
       (VALUES
           ('admin', '["act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view", "act:contract.tab.owner", "act:contract.tab.all", "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('gm', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('bdirector', '["act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view", "act:contract.tab.owner", "act:contract.tab.all", "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('pdirector', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view"]'::jsonb),
           ('odirector', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:asset.view", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('business', '["act:customer.tab.biz", "act:customer.tab.all", "act:customer.map.view", "act:contract.tab.owner", "act:contract.tab.all", "act:settle.bill.biz", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all"]'::jsonb),
           ('finance', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:settle.balance.view", "act:reim.tab.mine", "act:reim.tab.all", "act:inquiry.view", "act:pricingHistory.all", "act:coacct.view", "act:bank.view"]'::jsonb),
           ('hr', '["act:customer.tab.all", "act:customer.map.view", "act:contract.tab.all", "act:settle.bill.all", "act:reim.tab.mine", "act:reim.tab.all", "act:asset.view"]'::jsonb),
           ('pm', '["act:contract.tab.owner", "act:reim.tab.mine"]'::jsonb),
           ('pa', '["act:contract.tab.owner", "act:reim.tab.mine"]'::jsonb),
           ('employee', '["act:contract.tab.owner", "act:reim.tab.mine"]'::jsonb),
           ('assetadmin', '["act:asset.view"]'::jsonb)
       ) AS g(role_key, points)
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.role_key = g.role_key
   AND r.deleted = FALSE
   AND jsonb_typeof(f.data->'points') = 'array';
