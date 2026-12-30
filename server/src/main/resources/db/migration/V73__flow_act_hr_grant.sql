-- V73: flow:act 审批闸首次授角色 —— 此前全仓零角色持有 (admin 走超管通路例外),
--   资产五单 (V55/V71, 单节点「行政审核 role=hr」) 的 hr 审批人在 /api/flow/approve
--   被 @RequiresPoint("flow:act") 闸死 AUTH-403, 归还流冒烟实撞 (2026-10-20)。
--   授 hr(10) 点集载体 (V65 形状: jsonb 追加带守卫; seed auth.sql role 10 同批,
--   防 seed 重放抹键); 其余角色/流程类型的审批授权按需另行勾选, 本刀不扩。

UPDATE sys_field_data SET data = jsonb_set(data, '{points}',
    (data->'points') || '["act:flow:act"]'::jsonb)
WHERE biz_object = 'sysadmin.role' AND biz_id = 10
  AND jsonb_typeof(data->'points') = 'array'
  AND NOT data->'points' @> '["act:flow:act"]'::jsonb;
