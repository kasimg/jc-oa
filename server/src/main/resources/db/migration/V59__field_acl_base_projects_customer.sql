-- B3 项目域客户字段权限基线 (bootstrap退役计划 §四 B3; 用户裁决「PM 只能看简称」):
--   projects 行新挂 customerName/customerShort 两格 (Q-C 行内跨域显示字段, wire 键独立 = 独立开关,
--   与 customers 键的 name/short 格互不牵连), 登记默认 customerShort=VISIBLE / customerName=HIDE。
--   基线只录偏离登记默认的档位 (V45 R5 纪律: 不按 implication 向名单外角色推导):
--     pm                          customerShort=VISIBLE + customerName=HIDE ← 用户裁决显式钉 (不随登记默认漂移)
--     admin/business/bdirector/finance  customerName=VISIBLE ← V45 customers.name 全称档同名单, 现状详情页即真全称,
--                                                      断奶后全称唯一来源=行字段, 不录=该四档详情页回归成简称
--   不录的基线 (odirector/gm/pdirector/hr/supplier/employee) 吃登记默认: 简称可见/全称隐藏 ——
--   对 gm/odirector 等 customers.name=MASK 代号档恰为升格 (详情从代号变可读简称), 非回归。
--   幂等: jsonb 合并可重放 (V51 同式); 行由 V45 保证存在。无 DELETE。
UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "projects.customerShort":"VISIBLE","projects.customerName":"HIDE"}'::jsonb)
WHERE biz_object = 'sysadmin.field_acl_base.pm';

UPDATE sys_field_data SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
  "projects.customerShort":"VISIBLE","projects.customerName":"VISIBLE"}'::jsonb)
WHERE biz_object IN ('sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.business',
                     'sysadmin.field_acl_base.bdirector', 'sysadmin.field_acl_base.finance');
