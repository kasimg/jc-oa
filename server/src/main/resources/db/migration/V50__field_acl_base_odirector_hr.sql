-- FA3 刀 2 基线默认 seed 追加 (V45 同载体 sys_field_data, 层序=覆盖>基线>登记默认):
--   1) odirector 行: BASES 常量补登记后 baseOf("odirector") 命中自身 (原回落 admin),
--      字段基线随之脱离 admin 行 → 按 T-507 口径与 gm 完全一致 (short=VISIBLE, name 走登记 MASK);
--      写闸 writeAcl bases=["admin"] 不再命中 → 系统管理写端点对运营总监关 (F11/F3a 同根修复)。
--   2) hr 行: 人事对豁免键 (moneyExempt) 金额字段显式 HIDE —— 豁免折算只压登记默认层 (层 3),
--      基线层 (层 2) 显式条目命中即取, T-602「人事 16 字段全 HIDE」据此落地 (F4)。
--   幂等: ON CONFLICT DO NOTHING, 可重放; 无 DELETE。
INSERT INTO sys_field_data (biz_object, biz_id, data) VALUES
    ('sysadmin.field_acl_base.odirector', 0, '{"fields":{"customers.short":"VISIBLE"}}'::jsonb),
    ('sysadmin.field_acl_base.hr',        0, '{"fields":{"reimbursements.amount":"HIDE","settleApplies.price":"HIDE","settleApplies.bonus":"HIDE","settleBills.amount":"HIDE","settleBills.mid":"HIDE","settleBills.end":"HIDE"}}'::jsonb)
ON CONFLICT (biz_object, biz_id) DO NOTHING;
