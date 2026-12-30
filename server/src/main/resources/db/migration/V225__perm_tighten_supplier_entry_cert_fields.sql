-- 权限从严刀 (2026-11-07, 总板 279-280 / diff-PERM D3 三问) 两件事一批:
--
-- ① 摘供应商 (sys_role role_key='supplier', 载体 biz_id=4) 主站供应商管理入口三点:
--    menu:suppliers / page:suppliers / page:supplier 是 seed 挂错的内部管理页点 —— 供应商账号
--    在主站侧栏借此看到全部同行档案 (L16 D3 取证: 12 家同行 + 统一社会信用代码明文)。门户
--    自助功能走自己的点 (act:supplier.selfEdit / act:bill.gen / act:settle.confirm 等, 全保留),
--    「我的资料」在门户 /portal/profile, 不吃主站菜单点。V74 同形状: jsonb 数组逐点剔除带
--    存在守卫, 未授过的不动; seed auth.sql 同行同批摘 (防 reset-dev 重放抹回)。
--
-- ② 供应商证件四格 (legal 法人姓名 / regAddr 注册地址 / usci 统一社会信用代码 / legalIdNo
--    法人证件号) 的 fieldAcl 登记默认已收 HIDE (SupplierRowView 注解, 生成器同批),
--    基线只录偏离登记默认的档位 (V45 纪律): business / bdirector / finance / admin 四内部档
--    明文 (商务线两档 = V45 customers.name 全称档同名单, 财务+管理员同批), supplier 档明文
--    (自己看自己的档案不变; 门户激活 ensureRole 必挂 supplier 角色, NO_ROLE 漏挂边吃登记默认)。
--    其余基线 (pm/pdirector/gm/odirector/hr/employee) 不录 = 吃登记默认 HIDE。
--    幂等: jsonb 合并可重放 (V59 同式); 已有行由 V45 保证, supplier 行本批插入。无 DELETE。

-- ① 摘 role4 主站供应商管理入口三点
UPDATE sys_field_data SET data = jsonb_set(data, '{points}',
    (SELECT jsonb_agg(p) FROM jsonb_array_elements(data->'points') p
     WHERE p <> '"menu:suppliers"'::jsonb
       AND p <> '"page:suppliers"'::jsonb
       AND p <> '"page:supplier"'::jsonb))
WHERE biz_object = 'sysadmin.role'
  AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'supplier' AND deleted = FALSE)
  AND jsonb_typeof(data->'points') = 'array'
  AND data->'points' @> '["menu:suppliers"]'::jsonb;

-- ② 证件四格基线默认: 内部四档 + supplier 档 = VISIBLE
INSERT INTO sys_field_data (biz_object, biz_id, data) VALUES
    ('sysadmin.field_acl_base.supplier', 0,
     '{"fields":{"suppliers.legal":"VISIBLE","suppliers.regAddr":"VISIBLE","suppliers.usci":"VISIBLE","suppliers.legalIdNo":"VISIBLE"}}'::jsonb)
ON CONFLICT (biz_object, biz_id) DO NOTHING;

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "suppliers.legal":"VISIBLE","suppliers.regAddr":"VISIBLE","suppliers.usci":"VISIBLE","suppliers.legalIdNo":"VISIBLE"}'::jsonb)
WHERE biz_object IN ('sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.business',
                     'sysadmin.field_acl_base.bdirector', 'sysadmin.field_acl_base.finance');
