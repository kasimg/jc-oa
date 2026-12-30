-- =====================================================================
-- V76__asset_cat_replace.sql — 资产类别全量替换 (2026-10-20 拷问定稿)
--   * 旧 9 类物理删除, 新 11 类按甲方盘点清单灌入 (笔记本电脑…其他)。
--   * dict_code 一律留空: 发号链已整体删除 (24a7cd93 编号改纯人工), 标识降为
--     展示型描述, 空只是展示欠账; 导入三认照旧吃中文名/行 id。
--   * 本迁移只动字典不碰业务表: asset_item/asset_log/asset_repair/asset_warn_cfg
--     的清空为槽 1 oa-dev 一次性手工操作 (测试库), 不入迁移。
--   * dict_value 两位内部码轨 NOT NULL 约束照旧, 旧行已物理删, 编号从头复用无冲突。
-- =====================================================================

DELETE FROM sys_dict_data WHERE dict_type = 'assetCat';

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_code, dict_sort) VALUES
    ('assetCat', '笔记本电脑',           '01', NULL, 10),
    ('assetCat', '台式机',               '02', NULL, 20),
    ('assetCat', '显示器',               '03', NULL, 30),
    ('assetCat', '电脑配件',             '04', NULL, 40),
    ('assetCat', '服务器/存储/路由器',   '05', NULL, 50),
    ('assetCat', '手机/充电宝',          '06', NULL, 60),
    ('assetCat', '办公家具',             '07', NULL, 70),
    ('assetCat', '办公电器',             '08', NULL, 80),
    ('assetCat', '健身器材',             '09', NULL, 90),
    ('assetCat', '线缆',                 '10', NULL, 100),
    ('assetCat', '其他',                 '11', NULL, 110);

UPDATE sys_dict_type
SET remark = '资产类别字典 (V76 全量替换为甲方盘点 11 类; dict_code 留空, 引用走行 id)'
WHERE dict_type = 'assetCat';
