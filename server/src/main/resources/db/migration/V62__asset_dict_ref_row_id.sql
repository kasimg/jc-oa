-- =====================================================================
-- V62__asset_dict_ref_row_id.sql — 资产字典引用刷轨: dict_code 值 → sys_dict_data 行 id
--   (keyed 字典先行刀 S3; 计划档 docs/归档/任务计划-keyed字典英文标识-2026-10-19.md §三 S3)
--   * 架构定案 (2026-10-19 kasim 拍板): dict_code 降为展示型英文描述 (可改不断链),
--     业务引用统一走 sys_dict_data.id; 资产编号里嵌的英文码 = 生成时快照, 不用于回查
--     (回查走本列 id)。前提 = S2b 行级 diff 保存已落 (203d12ff, 字典覆写不再换行 id)。
--   * 刷轨映射 = sys_dict_data 按 dict_code JOIN (V56/V58 已把存量刷成 dict_code 值)。
--     dev 盘点 (T0①, 2026-10-19): asset_item 6 行中 org 命中 3 / cat 命中 4;
--     未命中 5 = org 空串×3 + cat 中文名×2 (「标注工位设备」「笔记本电脑」)——
--     未命中值一律留原值不洗, 读侧兼容 (归一三认兜底, 编辑保存后自然归一为 id)。
--   * asset_warn_cfg dev 空表: 无数据迁移, 只随语义改列注释 (新行由写侧归一落行 id)。
--   * org/cat 列保持 VARCHAR 存 id 文本 (未命中中文/空串才能同列共存, 强转 BIGINT 会炸);
--     行 id 只在库内流转 —— 不进代码常量 / 不进编号 / 不进导出契约 (计划 §四红线)。
--   * 只追加不 DOWN (红线 17)。
-- =====================================================================

UPDATE asset_item i
SET org = d.id::text
FROM sys_dict_data d
WHERE d.dict_type = 'assetOrg'
  AND d.dict_code = i.org;

UPDATE asset_item i
SET cat = d.id::text
FROM sys_dict_data d
WHERE d.dict_type = 'assetCat'
  AND d.dict_code = i.cat;

COMMENT ON COLUMN asset_item.org IS '引 sys_dict_data.id (assetOrg 行, 存文本), 显示名 join 反查; 编号里的英文码=生成时快照; 未命中存量留原值 (空串/中文名), 编辑保存后归一为 id';
COMMENT ON COLUMN asset_item.cat IS '引 sys_dict_data.id (assetCat 行, 存文本), 显示名 join 反查; 编号里的英文码=生成时快照; 未命中存量留原值 (空串/中文名), 编辑保存后归一为 id';
COMMENT ON COLUMN asset_warn_cfg.asset_cat IS '引 sys_dict_data.id (assetCat 行, 存文本), 显示名 join 反查 (S3 起行 id, 旧 dict_code 值由写侧归一兼容)';

-- DB 直查可读性排查面 (定案 §一7a+b 的视图腿): org/cat 是行 id, 裸表看不出公司/类别名,
-- 视图内联显示名与英文标识各一列。LEFT JOIN: 未命中存量留原值行照出 (label/code 出 NULL)。
-- 仅供 DB 直查/排查, 应用读写照旧走 asset_item 本表。
CREATE VIEW v_asset_item AS
SELECT i.*,
       o.dict_label AS org_label,
       o.dict_code  AS org_code,
       c.dict_label AS cat_label,
       c.dict_code  AS cat_code
FROM asset_item i
LEFT JOIN sys_dict_data o ON o.dict_type = 'assetOrg' AND o.id::text = i.org
LEFT JOIN sys_dict_data c ON c.dict_type = 'assetCat' AND c.id::text = i.cat;

COMMENT ON VIEW v_asset_item IS '资产台账可读性视图: org/cat 引 sys_dict_data.id, 此处内联 org_label/org_code/cat_label/cat_code; 未命中存量留原值故 label/code 可为 NULL; 仅供 DB 直查, 应用读写走 asset_item';
