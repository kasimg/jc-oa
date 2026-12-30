-- AS5 资产入库审核整体下线 (oa-src 3f48ec9 甲方拍板「入库不需要一步"确认"卡着删除」):
--   删端点 /api/asset/audit + 前端审核列/按钮/筛选 + 删除的「已审核」拦截腿 (assetCanDelete
--   只剩「有流转记录」一条硬闸); audited/audit_at/audit_by 三列随之退役 —— 下线=无残留,
--   端点与流转都删干净 (jc-oa 是真表有列, 与 oa-src JSONB「不再读写即消」同语义)。

ALTER TABLE asset_item DROP COLUMN IF EXISTS audited;
ALTER TABLE asset_item DROP COLUMN IF EXISTS audit_at;
ALTER TABLE asset_item DROP COLUMN IF EXISTS audit_by;
