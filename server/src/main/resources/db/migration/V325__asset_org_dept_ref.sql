-- =====================================================================
-- V325__asset_org_dept_ref.sql — 资产「使用部门」org 引用切换: 字典 assetOrg → 组织树部门
--   (固资按使用部门数据权限刀 切片1; 计划档 docs/任务计划-固资数据权限-2026-12-16.md §3.3)
--   * 回填算法 (Q1b/c/d 拍板): org 现值 = sys_dict_data(assetOrg) 行 id 文本 (V62 刷轨),
--     JOIN 字典拿 dict_label → 与 hros_department.name 精确同名匹配 + 三特例
--     (总公司→总经办 / 镇江管理区→项目部〔2026-12-17 修正: 原拍总经办改项目部〕 / 肇庆分公司→肇庆基地) → 改写为部门 id 文本。
--     部门按 name 查 id, 不硬编码任何运行库 id (生产树可能不同); 停用字典行照认
--     (历史引用可能指向停用行, 只排除逻辑删)。
--   * 未命中口径: 多名命中 / 部门树无同名 → 置 NULL; org 为 NULL/空串/未命中字典的
--     遗留值 (V62 留原值存量) 不在 JOIN 命中面, 原样维持不猜归属。
--     NULL = 无归属: 受限账号不可见, admin/全部档可见 (governance §12.2 白名单)。
--   * 幂等: 只改写 org 命中存活 assetOrg 字典行 id 的行; 字典随本迁移退役后
--     重跑零命中, 已回填为部门 id 的行不再二次回填。
--   * 字典退役: assetOrg 类型与全部行物理删 (含 dev 运行库用户手加行);
--     v_asset_item 视图 org 段换 hros_department.name 内联 (org_code 列随字典退役)。
--   * 让号: main 已至 V324 (kbfile 树/结算/考勤等线并入), 让号取 V325 (迁移红线 17 只追加)。
--   * 发版前生产字典值域只读盘点提醒已登记计划档 §四 (未命中清单 = 置 NULL 行)。
-- =====================================================================

WITH label_map AS (
    SELECT d.id AS dict_id,
           CASE d.dict_label
               WHEN '总公司'     THEN '总经办'
               WHEN '镇江管理区' THEN '项目部'
               WHEN '肇庆分公司' THEN '肇庆基地'
               ELSE d.dict_label
           END AS dept_name
    FROM sys_dict_data d
    WHERE d.dict_type = 'assetOrg' AND d.deleted = FALSE
),
resolved AS (
    SELECT lm.dict_id,
           CASE WHEN count(dept.id) = 1 THEN min(dept.id) END AS dept_id
    FROM label_map lm
    LEFT JOIN hros_department dept ON dept.name = lm.dept_name AND dept.deleted = FALSE
    GROUP BY lm.dict_id
)
UPDATE asset_item i
SET org = r.dept_id::text
FROM resolved r
WHERE i.org = r.dict_id::text;

COMMENT ON COLUMN asset_item.org IS '引 hros_department.id (存文本, V325 自字典 assetOrg 行 id 切换: label→部门名精确匹配+三特例回填, 未命中置 NULL); NULL=无归属 (受限账号不可见); 显示名 join 部门 name 反查';

-- 字典 assetOrg 退役 (类型 + 全部行; assetCat 不动)
DELETE FROM sys_dict_data WHERE dict_type = 'assetOrg';
DELETE FROM sys_dict_type WHERE dict_type = 'assetOrg';

-- 可读性视图换轨 (V62 原形 org 段引字典; org_code 列随字典退役, cat 段照旧)
DROP VIEW IF EXISTS v_asset_item;
CREATE VIEW v_asset_item AS
SELECT i.*,
       o.name       AS org_label,
       c.dict_label AS cat_label,
       c.dict_code  AS cat_code
FROM asset_item i
LEFT JOIN hros_department o ON o.deleted = FALSE AND o.id::text = i.org
LEFT JOIN sys_dict_data c ON c.dict_type = 'assetCat' AND c.id::text = i.cat;

COMMENT ON VIEW v_asset_item IS '资产台账可读性视图: org 引 hros_department.id (V325), cat 引 sys_dict_data.id; 此处内联 org_label/cat_label/cat_code; 未命中存量留原值故 label 可为 NULL; 仅供 DB 直查, 应用读写走 asset_item';