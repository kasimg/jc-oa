-- =====================================================================
-- V267__approval_asset_issue_lines.sql — 模板 40 (资产领用) 预设行 ext 整体覆盖
--   为单 lines 控件 (审批流优化线刀5「表单改版」, 2026-11-15 拍板):
--   * 领用型内置字段族退役 (资产下拉/用途不再内置), 表单全权 = lines 明细行:
--     asset 子件 (值 = assetCode, 必填) + number 数量列 (必填, 前端新行默认 1);
--     用途等字段移除 —— 要加说明走设计器追加自定义控件 (领用型开放追加, 其余内置型不开放)。
--   * 照 V247 报销预设先例: 定向 UPDATE 预设行; 区别在整覆盖 ext (设计器已改过领用模板的
--     存量形状也归一到拍板形状)。在途单零迁移 —— 回写兼容旧 ext.asset 单键
--     (AssetApprovalWriteBackNotifier 双形状)。
--   幂等: 定向 UPDATE 常量形状, 重放无变化。
-- =====================================================================

UPDATE hros_approval_custom_type
   SET ext = '{
         "controls": ["lines"],
         "meta": {
           "lines": {
             "name": "领用明细",
             "required": true,
             "hint": "",
             "content": "",
             "children": [
               { "t": "asset",  "name": "资产", "required": true },
               { "t": "number", "name": "数量", "required": true }
             ]
           }
         }
       }'::jsonb,
       updated_at = now()
 WHERE form_type = 40 AND deleted = FALSE;
