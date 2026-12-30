-- =====================================================================
-- V251__reim_drop_form_level_attach.sql — 报销表单级「发票凭证」控件退场
--   (2026-11-13 杂项修复刀, grill-me Q1/Q2 拍板):
--   * 发票凭证从表单级移到明细行内: 发票配不配、必不必填均由用户在
--     审批管理→表单设计自行决定, 种子不再预置 (dev 库 lines 的 attach
--     子控件用户已配好; 本迁移覆盖基准 = dev 库 2100 现值快照,
--     V238 种子形状已过时勿照抄);
--   * 整体覆盖 ext: meta 去 attach 节 + controls 去 "attach", lines 原样保留;
--   * 历史实例不受影响 (控件快照与附件存 approval_form 行 JSON, 按实例数据渲染);
--   * 幂等: 定向 UPDATE, 重放无变化行。整体覆盖语义: 各库若有人手改过
--     2100 模板会被盖 (用户知情同意, 判断没改过)。
-- =====================================================================

UPDATE hros_approval_custom_type
   SET ext = '{
     "meta": {
       "text": {"hint": "", "name": "报销事由", "content": "", "required": false},
       "lines": {
         "hint": "", "name": "报销明细", "content": "", "required": true,
         "children": [
           {"t": "dictPick", "name": "费用类型", "dictType": "expense_type", "required": true},
           {"t": "date", "name": "发生时间", "required": true},
           {"t": "amount", "name": "费用金额", "required": true},
           {"t": "textarea", "name": "费用说明", "required": false},
           {"t": "attach", "name": "", "required": false}
         ]
       },
       "project": {"hint": "", "name": "关联项目", "content": "", "required": false},
       "dictPick": {"hint": "", "name": "报销类型", "content": "", "dictType": "expense_flow_type", "required": true}
     },
     "controls": ["dictPick", "text", "project", "lines"]
   }'::jsonb,
       updated_at = now()
 WHERE form_type = 2100 AND deleted = FALSE;
