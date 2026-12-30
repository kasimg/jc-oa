-- =====================================================================
-- V149__hros_leave_type_name_align.sql — 考勤假期审计修正: 假种 8 码位词面对齐原站
--   证据两源一致 (recon/bundles/2haohr-business_metadata_metadata.pd.*.js holiday_type
--   枚举 + recon/samples/attendance-probe/024-vacation_type_list.json 实捕, 14 种全同):
--   1事假/2短期病假/3婚假/4丧假/5年假/6调休假/7产假/8陪产假/9路途假/10探亲假/
--   11看护假/12非出勤假/13产检假/14哺乳假。
--   V146 落库时只对到 1/2/5/6/7/8 六种, 3/4/9~14 词面错位且混入原站没有的
--   其他/育儿假/医疗期 —— 引用全走 code, 改名不断链; name 无唯一约束直改。
--   非码位口径不动: has_salary (原站演示租户 短期病假=false 系租户配置, 我方 true 保留);
--   unit 语义原站未取证, 仅 13 产检假随 V146 误标 2(小时) 归 1(天)。
-- =====================================================================

UPDATE hros_leave_type SET name = '婚假', updated_at = now() WHERE code = 3 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '丧假', updated_at = now() WHERE code = 4 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '路途假', updated_at = now() WHERE code = 9 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '探亲假', updated_at = now() WHERE code = 10 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '看护假', updated_at = now() WHERE code = 11 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '非出勤假', updated_at = now() WHERE code = 12 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '产检假', unit = 1, updated_at = now() WHERE code = 13 AND deleted = FALSE;
UPDATE hros_leave_type SET name = '哺乳假', updated_at = now() WHERE code = 14 AND deleted = FALSE;
