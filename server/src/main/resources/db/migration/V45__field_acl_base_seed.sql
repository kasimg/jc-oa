-- FA3 刀 2 基线默认 seed (设计稿 field-acl-registry §2.4/§2.5, R5/R7; 档位值源 = oa-src 3c97569):
--   两份旧词表节 (moneyKeepByBase / customerVisibleBases) 退役, 语义由本批基线默认行吸收 +
--   客户简称档位落地 (本刀唯一有意响应变化, 变更登记见提交信息)。
--   载体 = sys_field_data (V7, 零 DDL), biz_object 按基线 code 分档 (列 BIGINT 装不下 code,
--   biz_id 恒 0; 命名 FA4 定稿 R2), data = {"fields":{"<readKey>.<field>":"HIDE|MASK|VISIBLE"}}。
--   读侧 = RoleViewService 装配 RoleView.baselineStates 旁挂快照 → resolve() 层 2 (基线默认,
--   行内无条目不继承); 判定仍以登记簿 (fieldAcl) 为界, 未登记字段进不了判定。
--
--   档位表 (逐角色照录, R5 纪律: 不按「全称⇒简称」implication 向名单外角色推导扩展):
--     business / bdirector / admin  customers.name+short = VISIBLE   ← 吸收 customerVisibleBases
--     finance                       customers.name+short = VISIBLE   ← 3c97569 全称档 + R5 简称同录
--     pm                            customers.short = VISIBLE        ← 3c97569 简称档 (name 仍掩码)
--                                   projects.ap = VISIBLE            ← 吸收 moneyKeepByBase (pm keep-ap)
--     gm                            customers.short = VISIBLE        ← 3c97569 简称档
--   不录的基线 (pdirector/hr/supplier/employee) = 吃登记默认态: customers name/short=MASK。
--   pa (项目助理) 非基线 (§1.4), 运行时 RoleView.base 不出现 pa, 单列覆盖行没有判定入口可命中
--   = 死数据, R4 裁「随 pm 吃进, 不单列」, 故无 pa 行。
--   幂等: ON CONFLICT DO NOTHING (uk(biz_object,biz_id)), 可重放; 无 DELETE。

INSERT INTO sys_field_data (biz_object, biz_id, data) VALUES
    ('sysadmin.field_acl_base.business',  0, '{"fields":{"customers.name":"VISIBLE","customers.short":"VISIBLE"}}'::jsonb),
    ('sysadmin.field_acl_base.bdirector', 0, '{"fields":{"customers.name":"VISIBLE","customers.short":"VISIBLE"}}'::jsonb),
    ('sysadmin.field_acl_base.admin',     0, '{"fields":{"customers.name":"VISIBLE","customers.short":"VISIBLE"}}'::jsonb),
    ('sysadmin.field_acl_base.finance',   0, '{"fields":{"customers.name":"VISIBLE","customers.short":"VISIBLE"}}'::jsonb),
    ('sysadmin.field_acl_base.pm',        0, '{"fields":{"projects.ap":"VISIBLE","customers.short":"VISIBLE"}}'::jsonb),
    ('sysadmin.field_acl_base.gm',        0, '{"fields":{"customers.short":"VISIBLE"}}'::jsonb)
ON CONFLICT (biz_object, biz_id) DO NOTHING;
