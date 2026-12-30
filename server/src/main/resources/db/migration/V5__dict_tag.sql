-- =====================================================================
-- V5__dict_tag.sql — 字典/标签基座 (scaffold-dict-tag T1.1)
--   * sys_dict_data 加 ext_json (jsonb 通用扩展位: 打款公司全称/地址/电话等)
--   * 种子: 打款公司字典 (BR-DICT-2 初始值: 镇江嘉创/毕节嘉创/马鞍山)
--           标签分类字典 (§3.6.3: 标签分类作为字典类型; 项目标签落地, 客户标签预留)
--   * 菜单/权限点: 字典管理 + 标签管理, 并授权管理员角色
-- =====================================================================

ALTER TABLE sys_dict_data ADD COLUMN ext_json JSONB;
COMMENT ON COLUMN sys_dict_data.ext_json IS '扩展信息 (如打款公司全称/地址/电话; form-create 选项扩展)';

-- ---------------------------------------------------------------------
-- 1. 打款公司字典 (BR-DICT-2)
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('打款公司', 'pay_company', 0, 'BR-DICT-2: 条目=简称+全称+地址+电话 (扩展信息见 ext_json)');

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, ext_json) VALUES
    ('pay_company', '镇江嘉创', '镇江嘉创', 10,
     '{"fullName":"镇江嘉创","address":"","phone":""}'),
    ('pay_company', '毕节嘉创', '毕节嘉创', 20,
     '{"fullName":"毕节嘉创","address":"","phone":""}'),
    ('pay_company', '马鞍山', '马鞍山', 30,
     '{"fullName":"马鞍山","address":"","phone":""}');

-- ---------------------------------------------------------------------
-- 2. 标签分类字典 (§3.6.3: 标签分类作为字典类型; tag_ 前缀约定)
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark) VALUES
    ('项目标签', 'tag_project', 0, 'BR-TAG-1: 项目标签分类 (标签值=本类型下字典数据)'),
    ('客户标签', 'tag_customer', 0, '客户标签预留');

-- ---------------------------------------------------------------------
-- 3. 菜单/权限点 + 管理员授权
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (150, 100, '字典管理', 1, '/system/dict', 'system/dict/index', 'system:dict:list', 50, 0, 0),
    (151, 150, '新增字典', 2, NULL, NULL, 'system:dict:create', 10, 0, 0),
    (152, 150, '编辑字典', 2, NULL, NULL, 'system:dict:update', 20, 0, 0),
    (153, 150, '停用字典', 2, NULL, NULL, 'system:dict:toggle', 30, 0, 0),
    (160, 100, '标签管理', 1, '/system/tag', 'system/tag/index', 'system:tag:list', 60, 0, 0),
    (161, 160, '维护标签', 2, NULL, NULL, 'system:tag:update', 10, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT 1, id FROM sys_menu WHERE id >= 150;

SELECT setval(pg_get_serial_sequence('sys_dict_type', 'id'), (SELECT MAX(id) FROM sys_dict_type));
SELECT setval(pg_get_serial_sequence('sys_dict_data', 'id'), (SELECT MAX(id) FROM sys_dict_data));
