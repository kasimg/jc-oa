-- =====================================================================
-- V56__asset_cat_dict_code.sql — 资产类别刷轨: dict_value → dict_code (批次8 D4 裁决)
--   * 裁决 (2026-10-17 用户定): 资产类别全线统一 dict_code (BJBDN/TSJ/…), dict_value
--     (01/02/…) 类别域退役; save/import 写侧同刀改认 dict_code (AST-0004), 存量行在此刷轨。
--   * 映射 = sys_dict_data(assetCat) 按 dict_value→dict_code JOIN (dev 盘点: 8 行中 6 行命中,
--     01×3/02/04/09 → BJBDN×3/TSJ/BZGWSB/QT); 中文名混存行 (V35 老档「笔记本电脑」等 2 行)
--     不在 value→code 映射内照抄不动 (原站脏数据语义, AcctSchemaBatch3Test 同钉)。
--   * assetOrg (ZGS=01) 同构双轨同病 (org 5 行全 '01', 读侧 orgNameOf 认 dict_code) 只登记
--     未刷 —— 用户只裁了类别, org 不在本次映射。
--   * 只追加不 DOWN (红线 17); 不碰 asset_warn_cfg (存量 0 行, 新行随前端 F4 走 dict_code)。
-- =====================================================================

UPDATE asset_item i
SET cat = d.dict_code
FROM sys_dict_data d
WHERE d.dict_type = 'assetCat'
  AND d.dict_value = i.cat;
