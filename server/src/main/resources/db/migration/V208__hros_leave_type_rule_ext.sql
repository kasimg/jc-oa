-- =====================================================================
-- V208__hros_leave_type_rule_ext.sql — 假种规则参数 (配给刀②: 参数化规则落字典表)
--   hros_leave_type.ext JSONB, 发起口资格校验 (ApprovalLeaveEntitlementValidator) 消费。
--   JSON 形状 (键缺省 = 不启用该项):
--     entitlement   资格型标记: marriage婚假 / maternity产假 / paternity陪产假 /
--                   bereavement丧假 / prenatal产检假
--     attachLabel   必填附件名 (发起时 attachments 为空即拒); 空缺 = 不强制附件
--     attachMinDays 附件触发阈值: 本单合计折天 ≥ 阈值才必填 (病假 ≥1 天); 空缺 = 有附件名即恒必填
--     naturalDays   true = 天数按自然日连续 (婚/丧/产/陪产); 空缺 = 工作日口径
--     monthlyCapDays 自然月内已批+本单折天上限 (产检假每月 1 天)
--     maxDays       单笔天数上限 (丧假路途远最多 6 天, >3 天审批人把关)
--   种子幂等: 已配置过的库 (ext 非空) 不覆盖。
-- =====================================================================

ALTER TABLE hros_leave_type
    ADD COLUMN ext JSONB;
COMMENT ON COLUMN hros_leave_type.ext IS '假种规则参数 JSONB (entitlement/attachLabel/attachMinDays/naturalDays/monthlyCapDays/maxDays; 键缺省=不启用)';

UPDATE hros_leave_type SET ext = '{"attachMinDays":1,"attachLabel":"医院证明"}'::jsonb, updated_at = now()
 WHERE code = 2 AND deleted = FALSE AND ext IS NULL;
UPDATE hros_leave_type SET ext = '{"entitlement":"marriage","attachLabel":"结婚证","naturalDays":true}'::jsonb, updated_at = now()
 WHERE code = 3 AND deleted = FALSE AND ext IS NULL;
UPDATE hros_leave_type SET ext = '{"entitlement":"bereavement","maxDays":6,"naturalDays":true}'::jsonb, updated_at = now()
 WHERE code = 4 AND deleted = FALSE AND ext IS NULL;
UPDATE hros_leave_type SET ext = '{"entitlement":"maternity","attachLabel":"出生证明/出院记录/诊断证明","naturalDays":true}'::jsonb, updated_at = now()
 WHERE code = 7 AND deleted = FALSE AND ext IS NULL;
UPDATE hros_leave_type SET ext = '{"entitlement":"paternity","attachLabel":"出生证明","naturalDays":true}'::jsonb, updated_at = now()
 WHERE code = 8 AND deleted = FALSE AND ext IS NULL;
UPDATE hros_leave_type SET ext = '{"entitlement":"prenatal","monthlyCapDays":1}'::jsonb, updated_at = now()
 WHERE code = 13 AND deleted = FALSE AND ext IS NULL;
