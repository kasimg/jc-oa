-- AS2 折旧计提整体下线 (oa-src 25dd267 甲方拍板「折旧在 OA 外做」):
--   台账只剩「价格」(price 列保留), 折旧四参数列退役 —— 计提布尔/使用年限/残值率/起提月。
--   月折旧/累计折旧/净值本就不落列 (前端现算), 前端展示与现算随本单元一并下线。
--   audited 族 (入库审核) 归 AS5 另删, 本migration不碰。

ALTER TABLE asset_item DROP COLUMN IF EXISTS depreciate;
ALTER TABLE asset_item DROP COLUMN IF EXISTS use_months;
ALTER TABLE asset_item DROP COLUMN IF EXISTS residual_rate;
ALTER TABLE asset_item DROP COLUMN IF EXISTS dep_from;
