-- =====================================================================
-- V127__hros_job_level_three_tier.sql — 组织域骨架层 3b 段 1「职级三层」
--
--   * hros_job_channel  职级通道 (原站 job_level/channel; 行含 is_group/current_level_count)
--   * hros_job_group    通道下的分组 (原站 job_level/group, sup_channel_id 定归属)
--   * hros_job_level    补 grade 职等 (1..100)、channel_id、group_id 三列;
--                       存量 series/series_name 数据迁成通道行并回挂 channel_id, 存量行一行不丢。
--   * hros_position     补 job_level_id (岗位挂职级的单值最小面), 供「职级被岗位引用删除拦截」取证。
--
--   兼容镜像取舍: series/series_name/level_no 老列保留、放开 NOT NULL —— 理由 = 旧
--   GET /api/org/job-levels 平铺读口与旧前端弹窗仍按「序列 × 档级」提交/渲染, 删列会让老前端
--   报错; 新三层写口只写 channel_id/group_id/grade, 老列留空, 旧读口对老数据仍可读。
--   code 老列同样保留可空 (原站 add 必填仅 name+grade, 新行不再编造编码)。
--   current_level_count 不落表: 通道删除/列表每次现数 (随职级增删变化, 落列必然漂移)。
-- =====================================================================

CREATE TABLE hros_job_channel (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50) NOT NULL,
    is_group    BOOLEAN     NOT NULL DEFAULT FALSE,  -- 分组开关 (§7.5: is_group=false 也可建分组, 无接口约束)
    sort        INT         NOT NULL DEFAULT 99,     -- 原站新建默认尾置 (实测 sort=99)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_job_channel_name ON hros_job_channel (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_job_channel IS '职级通道 (原站 job_level/channel; current_level_count 读侧现数不落列)';

CREATE TABLE hros_job_group (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name           VARCHAR(50) NOT NULL,
    sup_channel_id BIGINT      NOT NULL,
    sort           INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_job_group_name ON hros_job_group (sup_channel_id, name) WHERE deleted = FALSE;
CREATE INDEX idx_hros_job_group_channel ON hros_job_group (sup_channel_id);
COMMENT ON TABLE hros_job_group IS '职级分组 (原站 job_level/group, sup_channel_id 定归属; 同通道内名称唯一为沙箱裁量)';

ALTER TABLE hros_job_level
    ADD COLUMN grade      INT,
    ADD COLUMN channel_id BIGINT,
    ADD COLUMN group_id   BIGINT;

-- 存量「序列 × 档级」→ 通道行: 同名序列合并成一条通道 (原站通道即三层之首, §7.5)
INSERT INTO hros_job_channel (name, is_group, sort)
SELECT DISTINCT COALESCE(NULLIF(BTRIM(series_name), ''), series), FALSE, 90
FROM hros_job_level
WHERE deleted = FALSE;

UPDATE hros_job_level l
SET channel_id = c.id
FROM hros_job_channel c
WHERE c.deleted = FALSE
  AND c.name = COALESCE(NULLIF(BTRIM(l.series_name), ''), l.series);

-- 职等回填: 存量档级序号即职等 (越界夹到 1..100, 保证新约束可上)
UPDATE hros_job_level
SET grade = LEAST(GREATEST(COALESCE(level_no, 1), 1), 100)
WHERE grade IS NULL;

ALTER TABLE hros_job_level
    ADD CONSTRAINT ck_hros_job_level_grade CHECK (grade BETWEEN 1 AND 100);
ALTER TABLE hros_job_level ALTER COLUMN grade SET NOT NULL;

-- 兼容镜像列放开必填 (新三层写口不再写它们; 老数据原值保留)
ALTER TABLE hros_job_level ALTER COLUMN code DROP NOT NULL;
ALTER TABLE hros_job_level ALTER COLUMN series DROP NOT NULL;
ALTER TABLE hros_job_level ALTER COLUMN series_name DROP NOT NULL;
ALTER TABLE hros_job_level ALTER COLUMN level_no DROP NOT NULL;

CREATE INDEX idx_hros_job_level_channel ON hros_job_level (channel_id);
CREATE INDEX idx_hros_job_level_group ON hros_job_level (group_id);
COMMENT ON COLUMN hros_job_level.grade IS '职等 1..100 (原站 grade/list 恒回 1..100 候选, §7.5)';
COMMENT ON COLUMN hros_job_level.series IS '兼容镜像列 (旧平铺读口用); 新三层写口留空, 数据真值在 channel_id';

-- 岗位挂职级: 原站 job_title.default_job_level_id 的单值最小面 (三键范围归岗位 B 档),
-- 不在此刀做岗位侧完整职级范围; 仅用于职级删除的「被岗位引用」取证。
ALTER TABLE hros_position ADD COLUMN job_level_id BIGINT;
CREATE INDEX idx_hros_position_job_level ON hros_position (job_level_id);
COMMENT ON COLUMN hros_position.job_level_id IS '岗位默认职级 (可空); 职级删除被岗位引用拦截 (原站 10208 语义)';
