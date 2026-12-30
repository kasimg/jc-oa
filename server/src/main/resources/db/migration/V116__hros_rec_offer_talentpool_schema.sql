-- =====================================================================
-- V116__hros_rec_offer_talentpool_schema.sql — hros 复刻招聘深化第二刀「Offer 链 + 人才库」
--   (recon/specs/recruitment.md §2.5/§3.4 形态; 原站 Offer 单发/详情/重发/撤回端点〔待探测〕,
--    只抓到 batch_valid_submit 与 offer_status 词面〔包〕, 本刀按自研轻闸收口并登记)。
--   * hros_rec_offer        Offer 签发: 候选人外键 + 薪资文案/数字双列 + 预计入职日 + 有效期 +
--                           状态 + 发出时间 + 候选人意见 + HR 备注。
--     〔自研定案〕状态五档 1 待发 / 2 已发待接受 / 3 已接受 / 4 已拒绝 / 5 已撤回 ——
--     原站 offer_status 词面「待回复1/已接受2/已失效3/已拒绝4」〔包〕语义不完全对齐
--     (本仓把「失效」改「撤回」显式动作化, 已接受/已拒绝/已撤回为终局定格态不可再改);
--     一人同时至多一张「有效」offer (待发或未回收) = partial unique (软删行与终局行不占位,
--     撤回后可再签新 offer = 原站「重发」的等价形态, 不建 parent 链〔YAGNI〕);
--     51 已发Offer / 52 待入职两档仍不进漏斗 (八档单链零改动), Offer 作为 50 录用档的
--     平行实体存在, 只以「存在已接受 offer」拦 50→53 已入职 (REC-1077, 照面试闸 REC-1066 手法);
--     模板渲染 / 邮件短信触达 / 候选人自助回执门户不做 (原站 offers/template 族〔包〕, 后置)。
--   * hros_rec_talentpool   人才库: 候选人外键 + 标签数组 JSONB + 入池备注;
--     一人一池位 partial unique (软删行不占位, 出池后可再入)。
--     〔自研定案〕原站人才库是独立档案实体 (talent + talent_group 树形文件夹 + 激活链〔包 §2.5〕),
--     本仓简化为「终局档候选人沉淀位」—— 只许 32 初筛淘汰 / 43 未录 / 54 放弃 入池
--     (53 已入职转员工口径不归人才库〔自研定案〕); 入池时间 = created_at (单源不另建列);
--     文件夹树 / 简历文件导入 / 人才激活 / 「转候选人重新跟进」全部不做
--     (漏斗不可逆纪律下重新跟进无落点, 登记后置, 见 recruitment.md 回填)。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V110/V114);
--   candidate_id 逻辑外键不加 DB FK 约束 (同渠道/职位挂靠口径)。
-- =====================================================================

CREATE TABLE hros_rec_offer (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_id  BIGINT        NOT NULL,             -- hros_rec_candidate (只挂 50 录用档, 写侧闸 REC-1071)
    salary_text   VARCHAR(100)  NOT NULL,             -- 薪资文案 (总包/口径自由文本, 展示主位)
    salary_amount NUMERIC(10,2) NOT NULL CHECK (salary_amount >= 0), -- 薪资金额 (BigDecimal 口径, 红线 5)
    entry_date    DATE          NOT NULL,             -- 预计入职日
    valid_until   DATE          NOT NULL,             -- Offer 有效期截止日 (超期不自动失效〔自研定案: 原站失效动作未取证〕)
    status        SMALLINT      NOT NULL DEFAULT 1 CHECK (status IN (1, 2, 3, 4, 5)), -- 1 待发/2 已发待接受/3 已接受/4 已拒绝/5 已撤回
    sent_at       TIMESTAMPTZ,                        -- 发出时间 (send 时落, 待发态为空)
    opinion       VARCHAR(500),                       -- 候选人回复意见 (accept/decline 登记时写)
    remark        VARCHAR(500),                       -- HR 签发备注
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 一人同时至多一张有效 offer (1 待发 / 2 已发待接受; 终局行与软删行不占位; 代码闸 REC-1072 + 此处兜底)
CREATE UNIQUE INDEX uk_hros_rec_offer_active
    ON hros_rec_offer (candidate_id) WHERE deleted = FALSE AND status IN (1, 2);
CREATE INDEX idx_hros_rec_offer_candidate ON hros_rec_offer (candidate_id);
CREATE INDEX idx_hros_rec_offer_status ON hros_rec_offer (status);
COMMENT ON TABLE hros_rec_offer IS 'Offer 签发链 (软删; 待发可编辑/发送, 已发只可接受/拒绝/撤回, 终局定格不可改 REC-1075/1076)';

CREATE TABLE hros_rec_talentpool (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    candidate_id BIGINT      NOT NULL,                -- hros_rec_candidate (只挂终局档 32/43/54, 写侧闸 REC-1081)
    tags         JSONB       NOT NULL DEFAULT '[]'::jsonb, -- 标签数组 (字符串数组快照, 同 job.channel_ids 口径)
    remark       VARCHAR(500),                        -- 入池备注 (原站 candidate_record2talent「加入原因」位〔包〕)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 一人一池位 (软删行不占位 = 出池后可再入; 代码闸 REC-1082 + 此处兜底)
CREATE UNIQUE INDEX uk_hros_rec_talentpool_candidate
    ON hros_rec_talentpool (candidate_id) WHERE deleted = FALSE;
COMMENT ON TABLE hros_rec_talentpool IS '人才库沉淀位 (软删; 终局档候选人入池, 出池 = 软删本行, 可再入)';
