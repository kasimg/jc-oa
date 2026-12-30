-- =====================================================================
-- V114__hros_rec_job_schema.sql — hros 复刻招聘深化第一刀「职位实体 + 面试安排」
--   (recon/specs/recruitment.md §2.1/§2.4 形态; Offer 链/人才库/批量导入继续后置)。
--   * hros_rec_job          招聘职位: 〔自研定案〕职位主数据复用 org 域 hros_position
--                           (V100 岗位主档), 招聘侧只建轻量扩展表 —— 一岗位一条在招记录
--                           (position_id 未删行内唯一, 写侧闸 REC-1052; 原站 job_position
--                           是独立实体挂 job_title_id 引用 orgs 岗系〔包 §2.1〕, 本仓不重建
--                           平行职位表)。列取原站表单必要子集: 对外职位名称/招聘人数/在招
--                           开关/职责要求文案/投放渠道 JSONB; 原站 work_type、城市薪资、
--                           审批态、发布外链、紧急程度、协作人全族不做 (差异登记回填)。
--   * hros_rec_interview    面试安排: 候选人外键 + 时刻 + 形式 + 地点/链接文案 + 状态 +
--                           结果意见。〔自研定案〕形式码值照原站 interview_way 枚举
--                           1 现场 / 2 电话 / 3 视频 (§2.4 〔包〕); 面试状态原站未取证
--                           (§3.5 新建/评价/签到族〔待探测〕) 自研四档 1 待面 / 2 完成 /
--                           3 爽约 / 4 取消。轮次单源 = 同候选人多条记录按时刻升序,
--                           不建 round 列 (YAGNI, 红线 H); 面试官多选/评价模板/签到码/
--                           邀约通知/日历冲突检测一律不做 —— 本刀只做轻闸 (排面状态闸
--                           REC-1064、录用前置闸 REC-1066)。
--   * hros_rec_candidate    ALTER 增 position_id 可空外键 (指向 hros_position, 与
--                           hros_rec_job.position_id 同一坐标口径)。既有行为不动:
--                           intent_position 自由文本列保留 (存量行 position_id = NULL,
--                           建档仍可只填文本), 新增挂靠是可空增量。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V110);
--   跨域引用 (hros_position) 与既有渠道引用同做逻辑外键, 不加 DB FK 约束。
-- =====================================================================

CREATE TABLE hros_rec_job (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    position_id  BIGINT       NOT NULL,        -- hros_position (org 岗位主档, 逻辑外键)
    title        VARCHAR(100) NOT NULL,        -- 对外职位名称 (写侧空值回落岗位主档名)
    headcount    INT NOT NULL CHECK (headcount BETWEEN 1 AND 999), -- 招聘人数 (REC-1053)
    recruiting   BOOLEAN NOT NULL DEFAULT TRUE, -- 在招开关 (只经 /job/toggle 改, 同档位只经 transition)
    duty_require VARCHAR(1000),                -- 职责与要求文案 (可空)
    channel_ids  JSONB      NOT NULL DEFAULT '[]'::jsonb, -- 投放渠道 id 快照 (hros_rec_channel, 展示位)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 一岗位一条在招记录 (软删行不占位; 代码闸 REC-1052 + 此处兜底)
CREATE UNIQUE INDEX uk_hros_rec_job_position ON hros_rec_job (position_id) WHERE deleted = FALSE;
CREATE INDEX idx_hros_rec_job_recruiting ON hros_rec_job (recruiting);
COMMENT ON TABLE hros_rec_job IS '招聘职位 (org hros_position 轻量扩展; 软删; 有候选人挂档不可删 REC-1054)';

CREATE TABLE hros_rec_interview (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_id BIGINT      NOT NULL,          -- hros_rec_candidate
    interview_at TIMESTAMPTZ NOT NULL,          -- 面试时刻 (东八区墙钟经 TimestamptzTypeHandler)
    way          SMALLINT    NOT NULL CHECK (way IN (1, 2, 3)),     -- 形式 1 现场/2 电话/3 视频 (原站枚举原值)
    place        VARCHAR(200) NOT NULL,         -- 地点/会议链接/联系电话文案 (单列口径〔自研定案〕)
    status       SMALLINT    NOT NULL DEFAULT 1 CHECK (status IN (1, 2, 3, 4)), -- 1 待面/2 完成/3 爽约/4 取消
    opinion      VARCHAR(500),                  -- 结果意见 (完成/爽约登记时写, 其余时刻原样)
    remark       VARCHAR(500),                  -- 备注 (安排动因/取消原因留痕位)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_rec_interview_candidate ON hros_rec_interview (candidate_id);
CREATE INDEX idx_hros_rec_interview_time ON hros_rec_interview (interview_at);
COMMENT ON TABLE hros_rec_interview IS '面试安排 (软删; 待面态可改, 完成/爽约经 finish, 取消经 cancel)';

ALTER TABLE hros_rec_candidate ADD COLUMN position_id BIGINT;
CREATE INDEX idx_hros_rec_candidate_position ON hros_rec_candidate (position_id);
COMMENT ON COLUMN hros_rec_candidate.position_id IS '应聘职位 (hros_position, 可空 = 仅留 intent_position 文本; 停用职位不可新挂 REC-1055)';
