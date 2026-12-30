-- =====================================================================
-- V132__hros_job_category_batch_shape.sql — 组织域 3c-1 段 2「岗位类别树对齐」
--
--   * 原站 job_title_group/add 是批量制 (§7.3 seq=124~129): 请求 {groups:[{title,
--     sup_job_title_group_id}]}, 单发也要包数组; 行上没有「编码」概念——沙箱骨架
--     列 hros_job_category.code 改为可缺省 (批量新建落空串), 唯一索引只罩非空编码,
--     兼容存量三类种子行 (SEED-CAT-*)。
--   * 原站类别名唯一性无观测 (§7.3): 沙箱维持「不查重名」现状 (无名称唯一索引),
--     有意偏离在此登记; 若后续观测到重名拦截, 再做名称闸而不复用 code 索引。
--   * tree 的 level/sort_text 不落列: 读口按 parent 链现算 level、按 id 现算
--     sort_text ("9999"+8 位, 与岗位侧面同形态, seq=128/130/262 实测)。
--   * delete 连带整棵子树 (原站无下级拦截, seq=267 实测); 沙箱保留「子树内有岗位
--     引用即拒」的数据完整性闸 (ORG-1013), 属有意偏离。
-- =====================================================================

ALTER TABLE hros_job_category ALTER COLUMN code SET DEFAULT '';

DROP INDEX uk_hros_job_category_code;
CREATE UNIQUE INDEX uk_hros_job_category_code ON hros_job_category (code)
    WHERE deleted = FALSE AND code <> '';

COMMENT ON COLUMN hros_job_category.code IS '类别编码 (沙箱骨架列, 原站无此列; 批量新建落空串, 仅非空值未删行内唯一)';
COMMENT ON TABLE hros_job_category IS '岗位类别树 (原站 job_title_group; 批量新建, 删除连带子树)';
