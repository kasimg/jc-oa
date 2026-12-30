-- =====================================================================
-- V62 · 丙2 负责人证件类型存量归一 (2026-10-19 批丙)
-- person_id_type 由自由文本归一到前端写死五项 (Q4 定稿, 不进字典):
--   身份证 / 护照 / 港澳居民来往内地通行证 / 台湾居民来往大陆通行证 / 其他
-- 词面映射纪律: 动手前撞库检查见并行连接, 按任务书跳过 distinct 实查, 全按词面认——
--   含「身份证」→身份证; 含「护照」→护照; 含「港澳」→港澳通行证; 含「台湾/台胞」→台湾通行证;
--   其余非空 → 其他 (认不出归其他); 空串是本列既有空档占位 (NOT NULL 空档存 ""), 不碰。
-- 幂等: 已是五标准值的行不在 WHERE 命中域, 重复执行零改动。
-- ---------------------------------------------------------------------
-- 手动重放参考 (仅 dev 库 flyway 失步时):
--   delete from flyway_schema_history where version = '62';
--   然后重启 8083 让整文件重放。
-- =====================================================================

UPDATE sup_supplier
SET person_id_type = CASE
        WHEN person_id_type LIKE '%身份证%'                    THEN '身份证'
        WHEN person_id_type LIKE '%护照%'                      THEN '护照'
        WHEN person_id_type LIKE '%港澳%'                      THEN '港澳居民来往内地通行证'
        WHEN person_id_type LIKE '%台湾%' OR person_id_type LIKE '%台胞%' THEN '台湾居民来往大陆通行证'
        ELSE '其他'
    END
WHERE btrim(person_id_type) <> ''
  AND person_id_type NOT IN ('身份证', '护照', '港澳居民来往内地通行证', '台湾居民来往大陆通行证', '其他');

COMMENT ON COLUMN sup_supplier.person_id_type IS '负责人证件类型 (V62 归一五值: 身份证/护照/港澳居民来往内地通行证/台湾居民来往大陆通行证/其他; 空串=历史空档占位; 前端写死不进字典)';
