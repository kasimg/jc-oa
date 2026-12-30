-- =====================================================================
-- V147__hros_leave_type_fix.sql — V146 缺列补丁: hros_leave_type 漏 id 主键列
--   (实体 BaseEntity 必需; 本机 dev 库 V146 已落库 checksum 冻结, 依「Flyway 只追加」
--    纪律在本刀补列。新环境若拿到修正版 V146 则 IF NOT EXISTS 幂等跳过。)
-- =====================================================================

ALTER TABLE hros_leave_type
    ADD COLUMN IF NOT EXISTS id BIGINT GENERATED ALWAYS AS IDENTITY;
DO $$
BEGIN
    IF NOT EXISTS (SELECT 1 FROM pg_constraint
                    WHERE conname = 'hros_leave_type_pkey'
                      AND conrelid = 'hros_leave_type'::regclass) THEN
        ALTER TABLE hros_leave_type
            ADD CONSTRAINT hros_leave_type_pkey PRIMARY KEY (id);
    END IF;
END $$;
