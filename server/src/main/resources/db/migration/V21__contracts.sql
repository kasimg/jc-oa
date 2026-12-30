-- V21: 客户合同管理 (t2.7, 对齐 app contracts.js v34; 三口径: 状态算出/节点是计划/一项目一合同)
--   cus_contract     客户合同 (terms 收款节点随主表 JSONB 整存整取, 与 app terms[] 同形)
--   prj_project 补 contract_id (一项目只挂一份合同, 部分唯一索引)
--   划界: 状态由服务层推算 (草稿/生效中/已到期/已终止), 不存字段; billed/got 由 AR 归集。
--   见 docs/specs/contracts.md

CREATE TABLE cus_contract (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    no         VARCHAR(64)   NOT NULL, -- 合同编号 (甲方/我方正式编号, 对账靠它)
    name       VARCHAR(200)  NOT NULL,
    customer_id BIGINT       NOT NULL,
    kind       VARCHAR(20)   NOT NULL DEFAULT '单项合同', -- 框架协议/单项合同/补充协议
    amount     NUMERIC(16,2) NOT NULL,
    tax_rate   NUMERIC(5,2)  NOT NULL DEFAULT 6,
    signed_on  DATE,                  -- 空=草稿态
    from_date  DATE,
    to_date    DATE,
    owner      VARCHAR(100),          -- 商务负责人
    terms      JSONB        NOT NULL DEFAULT '[]', -- 收款节点数组 [{k,name,pct,amount,dueOn,cond}]
    ended_on   DATE,                  -- 终止 = 唯一存储状态
    ended_why  VARCHAR(500),
    note       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_cus_contract_no UNIQUE (no),
    CONSTRAINT ck_cus_contract_amount CHECK (amount > 0)
);
COMMENT ON TABLE cus_contract IS '客户合同 (v34): 收入确认与催款依据; 状态由日期算出不给手改; 收款节点只是计划';

-- 一个项目只挂一份合同 (框架合同下可挂多项目); project 删改不级联
ALTER TABLE prj_project ADD COLUMN contract_id BIGINT;
CREATE UNIQUE INDEX uk_prj_contract ON prj_project (contract_id) WHERE contract_id IS NOT NULL;
COMMENT ON COLUMN prj_project.contract_id IS '挂载的客户合同 (一项目一合同, v34)';
