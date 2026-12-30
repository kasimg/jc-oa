-- =====================================================================
-- V248__payroll_si_merge_into_items.sql — 五险并入薪资项目 (2026-11-12 拍板, 刀 1a)
--   * 背景: V227 参保方案 (方案/版本/险种/登记 四表 + 页签) 与薪资项目已是「比例×基数」同构,
--     且险种个人部分本就落薪资项目列 (V227 sal_item_id) —— 归一到项目可删三层配置成本。
--   * 形态: 新计算类型 value_kind=11 (比例×基数), calc_config 装
--     rateBaseItemId (基数项目) + rate (比例) + groupRates ([{groupId, rate}] 按基地覆写)。
--     逐人基数住 hros_sal_archive.item_values (既有版本化机制, 调基 = 落新版本带生效日)。
--   * 预设 (比例冻结自 V227 现值; 甲方图 2026-10 口径):
--     基数 x2 (社保基数/公积金基数, kind 1 固定值) +
--     个人扣缴 x5 (养老 8% / 医疗 2% / 失业 0.5% / 补充医疗 0.5% / 公积金 12%) +
--     单位成本 x7 (养老 16% / 医疗 9% / 失业 0.5% / 工伤 0.2% / 生育 0.5% / 补充医疗 0% / 公积金 12%)。
--     单位成本项四布尔=只计企业成本 (不进工资条/不应税/不进实发)。
--   * 存量迁移: hros_si_enroll.base_amount → 对应员工档案新版本 (基数项值), source=2 (调薪,
--     V151 CHECK 只允许 1/2; 语义即「基数调整」)。
--   * 退役: V227 四表 DROP; V154 两聚合项 (社保个人缴纳/公积金个人缴纳) 软删 (逐险种列取代)。
--   * hros_soc_record 台账保留: 生成链按 kind 11 项目聚合 upsert (source=2), /social 页与报表零影响。
-- =====================================================================

-- ==== 0. value_kind 值域放宽到 11 (V234 停在 1..10; 内联原 CHECK 无名, PG 自动命名) ====
ALTER TABLE hros_sal_item DROP CONSTRAINT IF EXISTS hros_sal_item_value_kind_check;
ALTER TABLE hros_sal_item
    ADD CONSTRAINT hros_sal_item_value_kind_check CHECK (value_kind IN (1, 2, 3, 4, 5, 6, 7, 8, 9, 10, 11));

-- ==== 1-3. 预设 14 项 (2 基数 + 5 个人扣缴 + 7 单位成本) ====
-- 按名 upsert: 险种项目名在 V227 里已被引用 (现场先建过), 直接 INSERT 会撞未删唯一索引
-- uk_hros_sal_item_name —— 同名行一律收敛到本预设 (value_kind/四布尔/排序), 保证引擎口径生效。
INSERT INTO hros_sal_item (name, category, is_system, include_gross, taxable, include_net, include_cost,
                           sort_order, value_kind)
VALUES ('社保基数', 1, TRUE, FALSE, FALSE, FALSE, FALSE, 200, 1),
       ('公积金基数', 1, TRUE, FALSE, FALSE, FALSE, FALSE, 201, 1),
       ('养老', 2, TRUE, TRUE, FALSE, TRUE, FALSE, 210, 11),
       ('医疗', 2, TRUE, TRUE, FALSE, TRUE, FALSE, 211, 11),
       ('失业', 2, TRUE, TRUE, FALSE, TRUE, FALSE, 212, 11),
       ('补充医疗', 2, TRUE, TRUE, FALSE, TRUE, FALSE, 213, 11),
       ('公积金', 2, TRUE, TRUE, FALSE, TRUE, FALSE, 214, 11),
       ('养老（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 220, 11),
       ('医疗（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 221, 11),
       ('失业（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 222, 11),
       ('工伤（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 223, 11),
       ('生育（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 224, 11),
       ('补充医疗（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 225, 11),
       ('公积金（单位）', 1, TRUE, FALSE, FALSE, FALSE, TRUE, 226, 11)
ON CONFLICT (name) WHERE deleted = FALSE DO UPDATE
   SET category = EXCLUDED.category, is_system = EXCLUDED.is_system,
       include_gross = EXCLUDED.include_gross, taxable = EXCLUDED.taxable,
       include_net = EXCLUDED.include_net, include_cost = EXCLUDED.include_cost,
       sort_order = EXCLUDED.sort_order, value_kind = EXCLUDED.value_kind;

-- ==== 4. 比例与基数绑定 (calc_config) ====
-- 个人扣缴: 基数 = 社保基数 (公积金 = 公积金基数)
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0800)
 WHERE name = '养老' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0200)
 WHERE name = '医疗' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0050)
 WHERE name = '失业' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0050)
 WHERE name = '补充医疗' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '公积金基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.1200)
 WHERE name = '公积金' AND deleted = FALSE;

-- 单位成本侧
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.1600)
 WHERE name = '养老（单位）' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0900)
 WHERE name = '医疗（单位）' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0050)
 WHERE name = '失业（单位）' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0020)
 WHERE name = '工伤（单位）' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0050)
 WHERE name = '生育（单位）' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '社保基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.0000)
 WHERE name = '补充医疗（单位）' AND deleted = FALSE;
UPDATE hros_sal_item
   SET calc_config = jsonb_build_object(
        'rateBaseItemId', (SELECT id FROM hros_sal_item WHERE name = '公积金基数' AND deleted = FALSE LIMIT 1),
        'rate', 0.1200)
 WHERE name = '公积金（单位）' AND deleted = FALSE;

-- ==== 5. 存量参保登记基数 → 员工档案新版本 (按员工聚合成一条, 社保/公积金两基数各一项) ====
INSERT INTO hros_sal_archive (employee_id, enable_date, template_id, item_values, source, reason, remark)
SELECT e.employee_id,
       DATE '2026-11-01',
       (SELECT g.template_id FROM hros_sal_group_member m
          JOIN hros_sal_group g ON g.id = m.group_id AND g.deleted = FALSE
         WHERE m.employee_id = e.employee_id AND m.deleted = FALSE LIMIT 1),
       jsonb_agg(jsonb_build_object(
           'itemId', (SELECT id FROM hros_sal_item
                       WHERE name = CASE WHEN e.scheme_kind = 1 THEN '社保基数' ELSE '公积金基数' END
                         AND deleted = FALSE LIMIT 1),
           'amount', e.base_amount)),
       2,
       '参保方案迁移',
       'V248 五险并入薪资项目'
  FROM hros_si_enroll e
 WHERE e.deleted = FALSE
   AND NOT EXISTS (SELECT 1 FROM hros_sal_archive a
                    WHERE a.employee_id = e.employee_id
                      AND a.enable_date = DATE '2026-11-01'
                      AND a.deleted = FALSE)
 GROUP BY e.employee_id;

-- ==== 6. 退役聚合项 (V154 两条; 逐险种列取代) ====
UPDATE hros_sal_item SET deleted = TRUE
 WHERE name IN ('社保个人缴纳', '公积金个人缴纳') AND deleted = FALSE;

-- ==== 7. 退役 V227 四表 ====
DROP TABLE IF EXISTS hros_si_enroll;
DROP TABLE IF EXISTS hros_si_scheme_item;
DROP TABLE IF EXISTS hros_si_scheme_version;
DROP TABLE IF EXISTS hros_si_scheme;

-- ==== 8. 退役参保方案权限点 (si.policy / si.edit) ====
DELETE FROM sys_menu WHERE perms IN ('si.policy', 'si.edit');
