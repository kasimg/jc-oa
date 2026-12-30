-- =====================================================================
-- V382__reim_attribution_month__reim_attribution_month.sql — 项目报销费用发生日期与费用归属月
--   (spec operating-accounts ticket 02: 报销计入其他应付按费用归属月, 付款只计现金)
--   * reim_reimbursement 新增 occurred_on (费用发生日期) 与 attribution_month
--     (费用归属月 yyyy-MM); 历史行按 created_at 所在业务月回填, 缺少原始发生日期留空;
--   * 2100 报销模板追加顶层第二文本控件 text#2「费用归属月」(可选, yyyy-MM):
--     报销人可填, 留空由回写按明细首行「发生时间」取月份; 财务可经
--     POST /api/reim/attribution-month 调整 (reim.finance 点);
--   * 幂等: ALTER 用 IF NOT EXISTS, 模板仅缺 text#2 时更新。
-- =====================================================================

ALTER TABLE reim_reimbursement ADD COLUMN IF NOT EXISTS occurred_on DATE;
ALTER TABLE reim_reimbursement ADD COLUMN IF NOT EXISTS attribution_month VARCHAR(7);
COMMENT ON COLUMN reim_reimbursement.occurred_on IS '费用发生日期 (明细首行发生时间折值; 历史缺值留空)';
COMMENT ON COLUMN reim_reimbursement.attribution_month IS '费用归属月 yyyy-MM (默认发生月份; 财务可调整)';

UPDATE reim_reimbursement
   SET occurred_on = (created_at AT TIME ZONE 'Asia/Shanghai')::date,
       attribution_month = to_char(created_at AT TIME ZONE 'Asia/Shanghai', 'YYYY-MM')
 WHERE attribution_month IS NULL;

UPDATE hros_approval_custom_type
   SET ext = jsonb_set(
         jsonb_set(ext, '{controls}',
                   '["dictPick","text","project","text#2","lines"]'::jsonb, true),
         '{meta,text#2}',
         '{"name":"费用归属月","required":false,"hint":"yyyy-MM（留空默认取发生时间所在月份）"}'::jsonb,
         true),
       updated_at = now()
 WHERE form_type = 2100 AND deleted = FALSE
   AND NOT coalesce(ext->'controls', '[]'::jsonb) @> '["text#2"]'::jsonb;
