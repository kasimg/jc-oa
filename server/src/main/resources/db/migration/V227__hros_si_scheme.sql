-- =====================================================================
-- V227__hros_si_scheme.sql — 参保方案: 五险一金「基数×比例」配置化 (2026-11-09 拍板)
--   * 背景: 五险一金现状 = 定薪固定额 + /social 台账手录, 无比例无方案, 单位部分零消费。
--     甲方口径: 多方案并存 (两套参保地方案), 险种×固定比例, 每年调基。
--   * 方案头 × 版本 (生效年月, 调基=落新版本可追溯, 计薪按月取 enable ≤ 月初最新版)
--     × 险种行 (单位/个人比例 NUMERIC(6,4); personal 落列项目可空 = 仅算单位成本,
--     如工伤/生育个人 0%) × 参保登记 (员工直挂方案×个人基数; 2026-11-09 二次拍板:
--     方案组一层徒增概念成本, 删「组+组员」两层改员工直绑, 批量登记/按方案调基补回
--     批量便利; scheme_kind 冗余自方案险类, partial unique 兜底「一人一险类一条登记」)。
--   * 单位/个人聚合激活既有 hros_soc_record 台账 (fund_kind 1 社保/2 公积金各一条,
--     source=2 方案联动; source=1 手录行联动不碰) —— 本迁移给该表补 source 列。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V118/V123);
--   跨表逻辑外键不加 DB FK 约束; 金额 BigDecimal 口径 (红线 5)。
-- =====================================================================

CREATE TABLE hros_si_scheme (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50) NOT NULL,           -- 方案名 ≤15 字, 未删行内唯一 (SAL-1099)
    kind       SMALLINT    NOT NULL CHECK (kind IN (1, 2)), -- 1 社保 / 2 公积金
    enabled    BOOLEAN     NOT NULL DEFAULT TRUE, -- 停用拦新登记, 已登记照算
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_si_scheme_name ON hros_si_scheme (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_si_scheme IS '参保方案头 (社保/公积金 分险类; 版本化调基; 软删; 有参保登记引用拒删 SAL-1100)';

CREATE TABLE hros_si_scheme_version (
    id            BIGINT   GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    scheme_id     BIGINT   NOT NULL,            -- hros_si_scheme (逻辑外键)
    enable_year   SMALLINT NOT NULL CHECK (enable_year BETWEEN 1970 AND 2100),
    enable_month  SMALLINT NOT NULL CHECK (enable_month BETWEEN 1 AND 12),
    remark        VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_si_version_period
    ON hros_si_scheme_version (scheme_id, enable_year, enable_month) WHERE deleted = FALSE;
CREATE INDEX idx_hros_si_version_scheme ON hros_si_scheme_version (scheme_id);
COMMENT ON TABLE hros_si_scheme_version IS '参保方案版本 (生效年月唯一; 计薪按月取 enable≤月初最新版; 软删)';

CREATE TABLE hros_si_scheme_item (
    id            BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    version_id    BIGINT        NOT NULL,      -- hros_si_scheme_version (逻辑外键)
    name          VARCHAR(30)   NOT NULL,      -- 险种名: 养老/失业/工伤/医疗/补充医疗/生育/公积金
    company_rate  NUMERIC(6,4)  NOT NULL DEFAULT 0 CHECK (company_rate BETWEEN 0 AND 1),
    personal_rate NUMERIC(6,4)  NOT NULL DEFAULT 0 CHECK (personal_rate BETWEEN 0 AND 1),
    sal_item_id   BIGINT,                      -- hros_sal_item 个人缴纳落列项目 (可空=仅算单位成本; 非空须启用扣项 SAL-1109)
    sort          SMALLINT      NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_si_item_version ON hros_si_scheme_item (version_id);
COMMENT ON TABLE hros_si_scheme_item IS '参保方案险种行 (单位/个人比例; personal 落列项目映射; 随版本整批维护)';

CREATE TABLE hros_si_enroll (
    id          BIGINT        GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT        NOT NULL,        -- hros_employee
    scheme_id   BIGINT        NOT NULL,        -- hros_si_scheme (逻辑外键)
    scheme_kind SMALLINT      NOT NULL CHECK (scheme_kind IN (1, 2)), -- 冗余自方案险类 (一人一险类一条登记, SAL-1106 + 下方兜底)
    base_amount NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (base_amount >= 0), -- 个人缴费基数 (个别例外改行内; 每年调基走按方案批量刷)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_si_enroll_scheme ON hros_si_enroll (scheme_id);
CREATE INDEX idx_hros_si_enroll_employee ON hros_si_enroll (employee_id);
-- 一人一险类只一条登记 (社保/公积金各一; 换参保方案先摘, 代码闸 SAL-1106; 照薪资组 V118 口径)
CREATE UNIQUE INDEX uk_hros_si_enroll_emp_kind ON hros_si_enroll (employee_id, scheme_kind)
    WHERE deleted = FALSE;
COMMENT ON TABLE hros_si_enroll IS '参保登记 (员工直挂方案×个人基数; 逐人基数可不同; 软删)';

-- 社保台账激活: 补来源位 (1 手录 / 2 方案联动; 方案联动只写自己的行, 手录行不碰)
ALTER TABLE hros_soc_record ADD COLUMN source SMALLINT NOT NULL DEFAULT 1 CHECK (source IN (1, 2));
COMMENT ON COLUMN hros_soc_record.source IS '来源: 1 手录 / 2 参保方案联动 (V227)';

-- ==== 演示种子 (图1 甲方口径照抄: 2026-10 两套参保地方案, 比例固定; 不建登记, 圈定走 UI 动线) ====
-- 落列项目按名子查询: 槽库已建逐险种项目则映射落列, 全新库 NULL = 仅单位成本 (结构仍在)。

INSERT INTO hros_si_scheme (name, kind, enabled) VALUES
    ('社保-镇江2026', 1, TRUE),
    ('公积金-镇江2026', 2, TRUE);

INSERT INTO hros_si_scheme_version (scheme_id, enable_year, enable_month, remark)
SELECT id, 2026, 10, '演示首版' FROM hros_si_scheme WHERE deleted = FALSE;

INSERT INTO hros_si_scheme_item (version_id, name, company_rate, personal_rate, sal_item_id, sort)
SELECT v.id, x.name, x.company_rate, x.personal_rate, x.sal_item_id, x.sort
FROM hros_si_scheme_version v
JOIN hros_si_scheme s ON s.id = v.scheme_id AND s.kind = 1 AND s.deleted = FALSE
CROSS JOIN (VALUES
    ('养老',     0.1600, 0.0800, (SELECT id FROM hros_sal_item WHERE name = '养老' AND deleted = FALSE LIMIT 1), 1),
    ('失业',     0.0050, 0.0050, (SELECT id FROM hros_sal_item WHERE name = '失业' AND deleted = FALSE LIMIT 1), 2),
    ('工伤',     0.0020, 0.0000, NULL, 3),
    ('医疗',     0.0900, 0.0200, (SELECT id FROM hros_sal_item WHERE name = '医疗' AND deleted = FALSE LIMIT 1), 4),
    ('补充医疗', 0.0000, 0.0050, (SELECT id FROM hros_sal_item WHERE name = '补充医疗个人缴纳' AND deleted = FALSE LIMIT 1), 5),
    ('生育',     0.0050, 0.0000, NULL, 6)
) AS x(name, company_rate, personal_rate, sal_item_id, sort)
WHERE v.deleted = FALSE;

INSERT INTO hros_si_scheme_item (version_id, name, company_rate, personal_rate, sal_item_id, sort)
SELECT v.id, '公积金', 0.1200, 0.1200,
       (SELECT id FROM hros_sal_item WHERE name = '公积金个人缴纳' AND deleted = FALSE LIMIT 1), 1
FROM hros_si_scheme_version v
JOIN hros_si_scheme s ON s.id = v.scheme_id AND s.kind = 2 AND s.deleted = FALSE
WHERE v.deleted = FALSE;
