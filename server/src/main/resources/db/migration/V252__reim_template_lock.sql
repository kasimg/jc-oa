-- =====================================================================
-- V252__reim_template_lock.sql — 报销模板固化 (2026-11-13 拍板, 报销模板固化刀):
--   * 2100 行 ext 整体覆盖为用户改定的基准形状: 顶层 dictPick(报销类型)/text(事由)/
--     project(关联项目)/lines(报销明细) 四件, 明细固定五列 (费用类型/发生时间/费用金额/
--     费用说明/发票凭证, 后四列与费用金额同序); 不含顶层金额控件 (金额以明细合计回填 amount 列);
--   * 形状从此由保存口闸保护 (preset 2100 的 lines.children 与内置不一致即拒, 见
--     ApprovalCtrlPropsValidator), 设计器右侧面板对 2100 明细块只放行控件名;
--   * 历史实例不受影响 (控件快照与附件存 approval_form 行 JSON, 按实例数据渲染);
--   * 幂等: 定向 UPDATE, 重放无变化行。整体覆盖语义: 各库若有人手改过 2100 模板会被盖
--     (用户知情同意, 判断没改过)。
-- =====================================================================

UPDATE hros_approval_custom_type
   SET ext = '{
     "meta": {
       "dictPick": {"name": "报销类型", "dictType": "expense_flow_type", "required": true},
       "text": {"name": "报销事由", "required": false},
       "project": {"name": "关联项目", "required": false},
       "lines": {
         "name": "报销明细", "required": true,
         "children": [
           {"t": "dictPick", "name": "费用类型", "dictType": "expense_type", "required": true},
           {"t": "date", "name": "发生时间", "required": true},
           {"t": "amount", "name": "费用金额", "required": true},
           {"t": "textarea", "name": "费用说明", "required": false},
           {"t": "attach", "name": "", "required": true}
         ]
       }
     },
     "controls": ["dictPick", "text", "project", "lines"]
   }'::jsonb,
       updated_at = now()
 WHERE form_type = 2100 AND deleted = FALSE;
