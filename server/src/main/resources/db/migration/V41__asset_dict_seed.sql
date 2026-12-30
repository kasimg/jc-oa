-- =====================================================================
-- V41__asset_dict_seed.sql — 资产公司/类别字典化首批种子 (CT3)
--   * 公司 (assetOrg) / 资产类别 (assetCat) 自代码枚举迁入字典 (问题汇总 :91-95):
--     dict_value = 内部码 (资产编号前两段沿用两位码, 存量测试数据零兼容包袱),
--     dict_code = 英文标识 (AS3 新编码规则 {公司标识}-{类别标识}-{YYmmdd}-{序号}-{首字母} 吃它)。
--   * 类型名 assetOrg/assetCat 照前端 biz/dict.ts KEYED_DICTS 键, 带键值型抽屉形态由 CT5 消费。
--   * 英文标识为首批新拟 (拼音首字母; oa-src 运行时库 DICT 未录标识无可抄), 页面可改。
--   * 读侧归一 (AssetQueryService) 只认启用行的 dict_value/dict_label, 本 seed 为唯一初始值源。
-- =====================================================================

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark) VALUES
    ('公司 / 子公司', 'assetOrg', 0, '资产编号第一段 (原 AssetOrgEnum 迁入; dict_value=内部码, dict_code=英文标识)'),
    ('资产类别', 'assetCat', 0, '资产编号第二段 (原 AssetCategoryEnum 迁入; dict_value=两位内部码, dict_code=英文标识)');

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_code, dict_sort) VALUES
    ('assetOrg', '总公司', '01', 'ZGS', 10),
    ('assetCat', '笔记本电脑', '01', 'BJBDN', 10),
    ('assetCat', '台式机', '02', 'TSJ', 20),
    ('assetCat', '显示器', '03', 'XSQ', 30),
    ('assetCat', '标注工位设备', '04', 'BZGWSB', 40),
    ('assetCat', '服务器 / 存储', '05', 'FWQCC', 50),
    ('assetCat', '手机 / 平板', '06', 'SJPB', 60),
    ('assetCat', '办公家具', '07', 'BGJJ', 70),
    ('assetCat', '门禁 / 工牌', '08', 'MJGP', 80),
    ('assetCat', '其他', '09', 'QT', 90);
