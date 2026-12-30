-- =====================================================================
-- V58__asset_org_dict_code.sql — 资产公司刷轨: dict_value → dict_code (批次8 F8 裁决)
--   * 裁决 (2026-10-17 用户定「全部全站统一」): assetOrg 与 assetCat 同构双轨 (同病),
--     全线统一 dict_code (ZGS), dict_value (01) 公司域退役; save/import 写侧同刀改认
--     dict_code (AST-0005), 存量行在此刷轨。
--   * 映射 = sys_dict_data(assetOrg) 按 dict_value→dict_code JOIN (dev 盘点: 8 行中 5 行命中,
--     org 全 '01' → ZGS; V56 时登记的同病存量由此收敛); NULL 3 行不在映射照抄不动。
--   * 只追加不 DOWN (红线 17); 写侧 AST-0005 传旧码 '01' 折错负例已钉 (AssetWriteChainTest)。
-- =====================================================================

UPDATE asset_item i
SET org = d.dict_code
FROM sys_dict_data d
WHERE d.dict_type = 'assetOrg'
  AND d.dict_value = i.org;
