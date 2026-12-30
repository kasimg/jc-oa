-- =====================================================================
-- V70__kbfile_dict_seed.sql — 公司资料类目字典初始集 (KB8 收口)
--   * kbfileCat 播种照 V41 assetCat 先例: migration 为唯一初始值源, seed
--     system.sql 不带 (reset-dev DELETE 清单不含本键, 复位不丢)。
--   * plain 字典 label=value=中文名 (CT4「单据认名称」口径), 不带 dict_code;
--     前端 dictLabels 现读, 字典管理 UI 同表运行期可增删。
--   * 六项 = 任务计划 2026-10-19 拍板初始集 (制度定稿/表单模板/合同模板/
--     VI 源文件/扫描件/其他); 上传抽屉与列表筛选同源消费。
-- =====================================================================

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark) VALUES
    ('公司资料类目', 'kbfileCat', 0, '公司资料上传/筛选用类目 (六项初始集, 字典管理可增删)');

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort) VALUES
    ('kbfileCat', '制度定稿', '制度定稿', 10),
    ('kbfileCat', '表单模板', '表单模板', 20),
    ('kbfileCat', '合同模板', '合同模板', 30),
    ('kbfileCat', 'VI 源文件', 'VI 源文件', 40),
    ('kbfileCat', '扫描件', '扫描件', 50),
    ('kbfileCat', '其他', '其他', 60);
