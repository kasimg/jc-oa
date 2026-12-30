-- =====================================================================
-- V110__hros_recruitment_schema.sql — hros 复刻五期「招聘」自研精简首刀
--   (候选人台账 + 漏斗流转; 面试安排/Offer/内推链/人才库/统计分析全部后置,
--    差异登记 recon/specs/recruitment.md 回填)。
--   * hros_rec_channel      招聘渠道: 名称(未删行内唯一) + 启用开关 + 排序;
--                           原站 show_color 颜色列一期不做〔自研定案: 演示端无颜色选择器,
--                           列表按 sort_order 展示〕; 外部招聘网站对接(bello/6 站发布)排除。
--   * hros_rec_candidate    候选人: 姓名/手机/意向职位(自由文本, 职位实体 hros_rec_position
--                           本刀不做〔自研裁剪: 原站 candidate_record 挂 job_position 外键,
--                           职位 CRUD + 审批 + 发布链体量远超首刀, 先以字符串留位〕)
--                           + 渠道外键 + 漏斗状态 + 投递日期 + 备注;
--                           同渠道同手机 partial unique 防撞档 (口径: 候选人=投递记录,
--                           同一人跨渠道/换渠道仍可建档, 同渠道重复投递拒 REC-1012)。
--   * hros_rec_stage_log    漏斗状态流转留痕: 候选人×(from→to)×时刻×备注, append-only
--                           (代码侧禁 UPDATE/DELETE, 红线 D18); 建档登记记 from_status NULL 行。
--   漏斗状态值域〔自研定案, 取原站枚举 30~54 原值裁剪, 档位差异见 RecruitmentStageEnum 注释〕:
--   30 待初筛 / 31 初筛通过 / 32 初筛淘汰(终局) / 40 面试中 / 43 未录(终局)
--   / 50 录用 / 53 已入职(终局) / 54 放弃(终局)。
--   「已入职」与 personnel 域联动 (候选人转员工) 本刀不做, 后置登记; 故不加员工桥接列
--   (YAGNI, 红线 H「以后可能」钩子不预留)。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102/V108)。
-- =====================================================================

CREATE TABLE hros_rec_channel (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,             -- 渠道名 (未删行内唯一, 写侧闸 REC-1002)
    enabled     BOOLEAN NOT NULL DEFAULT TRUE,     -- 启用开关 (停用渠道不可新挂候选人)
    sort_order  INT NOT NULL DEFAULT 0 CHECK (sort_order BETWEEN 0 AND 9999), -- 展示排序 (小在前)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_rec_channel_name ON hros_rec_channel (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_rec_channel IS '招聘渠道 (软删; 有候选人挂档不可删 REC-1030)';

CREATE TABLE hros_rec_candidate (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name             VARCHAR(100) NOT NULL,        -- 候选人姓名
    mobile           VARCHAR(20)  NOT NULL,        -- 手机 (11 位闸在写侧 REC-1011; 演示 199 虚号)
    intent_position  VARCHAR(100) NOT NULL,        -- 意向职位 (自由文本, 职位实体后置〔自研裁剪〕)
    channel_id       BIGINT       NOT NULL,        -- hros_rec_channel
    status           SMALLINT     NOT NULL
        CHECK (status IN (30, 31, 32, 40, 43, 50, 53, 54)), -- 漏斗档位 (RecruitmentStageEnum)
    remark           VARCHAR(500),                 -- 备注 (可空)
    apply_date       DATE         NOT NULL,        -- 投递日期 (空 = 建档当日, 写侧默认)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 同渠道同手机防撞档 (软删行不占位; 代码闸 REC-1012 + 此处兜底)
CREATE UNIQUE INDEX uk_hros_rec_candidate_channel_mobile
    ON hros_rec_candidate (channel_id, mobile) WHERE deleted = FALSE;
CREATE INDEX idx_hros_rec_candidate_status ON hros_rec_candidate (status);
CREATE INDEX idx_hros_rec_candidate_channel ON hros_rec_candidate (channel_id);
COMMENT ON TABLE hros_rec_candidate IS '候选人 (投递记录口径: 同一人可跨渠道多次建档; 软删)';

CREATE TABLE hros_rec_stage_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_id  BIGINT      NOT NULL,             -- hros_rec_candidate
    from_status   SMALLINT,                         -- 流转前档位 (建档登记行 = NULL)
    to_status     SMALLINT    NOT NULL CHECK (to_status IN (30, 31, 32, 40, 43, 50, 53, 54)),
    remark        VARCHAR(500),                     -- 流转备注 (可空; 淘汰/放弃动因留痕位)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_rec_stage_log_candidate ON hros_rec_stage_log (candidate_id);
COMMENT ON TABLE hros_rec_stage_log IS '漏斗流转留痕 (append-only: 代码侧禁 UPDATE/DELETE, 红线 D18)';
