-- =====================================================================
-- V31__schema_convergence.sql — 抓包 107 表 vs V1–V30 收敛 (S2, 2026-09-22)
--   依据: 本仓前端定稿域 + docs/api-contracts/schema-diff.md (逐 key 处置表)
--   内容: ① 供应商邀约流/材料档案 (sup_* 新表 4 + 加列)
--         ② 项目计价区间/成员/操作留痕 (prj_*)
--         ③ 结算催办/材料/编辑位 (settle_*)
--         ④ 合同附件、报销发票件、银行流水补列
--         ⑤ 系统配置 渠道/自定义工作流 (sys_*)
--   不做: 业务 seed (用户裁决: S2 完全不做, 数据随各 D unit 接线灌入);
--         HR/账务/研发加计 裁剪域不建表; 菜单/字典数据调整划各 D unit。
--   此后 Flyway 号段冻结: D 线 schema 问题打回 S 线独占通道, 不许新增 migration。
--   惯例照 V9–V21: BIGINT identity 主键、无外键约束(逻辑关联)、审计五列
--   (留痕类 append-only 免 updated/deleted)、值域由 service 层校验。
-- =====================================================================

-- ---------------------------------------------------------------------
-- ① 供应商域: 邀约流 + 材料档案 + 经验 + 变更申请双通道
-- ---------------------------------------------------------------------
ALTER TABLE sup_supplier ADD COLUMN invited_by VARCHAR(100);
COMMENT ON COLUMN sup_supplier.invited_by IS '邀约人 (本仓优化稿邀约入驻流; 抓包 suppliers[].invitedBy)';
COMMENT ON COLUMN sup_supplier.status IS '档案状态: 0 启用 1 停用 2 待供应商完善 (邀约建号初始态, 值域 service 校验)';

-- 一次性邀约 token: 7 天有效; 重发=作废旧行(used_at 置作废时间)留新行
CREATE TABLE sup_invite (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id BIGINT       NOT NULL,
    token       VARCHAR(64)  NOT NULL,
    created_by  VARCHAR(100),                       -- 邀约人显示名 (商务)
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    expires_at  TIMESTAMPTZ  NOT NULL,              -- created_at + 7d
    used_at     TIMESTAMPTZ,                        -- NULL=有效; 非NULL=已用/已作废
    CONSTRAINT uk_sup_invite_token UNIQUE (token)
);
CREATE INDEX idx_sup_invite_supplier ON sup_invite (supplier_id, created_at DESC);
COMMENT ON TABLE sup_invite IS '供应商邀约 token (本仓优化稿: 链接不含口令, 供应商自设密码)';

-- 材料档案文件: 抓包 7 个数组按 kind 归一 (base=候选材料)
CREATE TABLE sup_file (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id BIGINT       NOT NULL,
    kind        VARCHAR(20)  NOT NULL,              -- base/license/legalId/credit/tax/other
    name        VARCHAR(300) NOT NULL,
    size        BIGINT       NOT NULL DEFAULT 0,
    mime        VARCHAR(100),
    expiry      DATE,                               -- 随件有效期 (如信用报告)
    uploaded_by VARCHAR(100),
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_sup_file_supplier ON sup_file (supplier_id, kind);
COMMENT ON TABLE sup_file IS '供应商材料文件 (licenseFiles/legalIdFiles/creditFiles/taxFiles/otherFiles/bases/files → kind 区分)';

CREATE TABLE sup_exp (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id BIGINT       NOT NULL,
    name        VARCHAR(200) NOT NULL,              -- 经验/案例名
    party       VARCHAR(200),                       -- 合作方
    intro       VARCHAR(500),                       -- 简介 (如 日均 20 万条)
    scale       VARCHAR(50),                        -- 量级
    amount_wan  NUMERIC(14,2),                      -- 金额 (万元)
    sort_no     INT          NOT NULL DEFAULT 0,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_sup_exp_supplier ON sup_exp (supplier_id, sort_no);
COMMENT ON TABLE sup_exp IS '供应商经验/案例 (详情「经验」页签)';

-- 变更申请审批单: 「供应商发起 → 商务确认」双通道
CREATE TABLE sup_change_req (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         VARCHAR(32)  NOT NULL,             -- SRxxxx (抓包 id)
    supplier_id  BIGINT       NOT NULL,
    state        VARCHAR(20)  NOT NULL,             -- 待商务确认/已生效/已驳回
    fields       JSONB        NOT NULL DEFAULT '[]', -- 字段级 diff [{k,label,from,to}]
    payload      JSONB        NOT NULL DEFAULT '{}', -- 变更全量快照 (确认后回写主档)
    note         VARCHAR(500),
    initiated_by VARCHAR(100) NOT NULL,
    initiated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    reviewed_by  VARCHAR(100),
    reviewed_at  TIMESTAMPTZ,
    created_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by   BIGINT,
    updated_at   TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by   BIGINT,
    deleted      BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sup_change_req_code UNIQUE (code)
);
CREATE INDEX idx_sup_change_req_supplier ON sup_change_req (supplier_id, initiated_at DESC);
COMMENT ON TABLE sup_change_req IS '供应商变更申请单 (初始完善与变更均需商务确认; steps 由本行序列化派生)';

ALTER TABLE sup_contact ADD COLUMN is_main BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE sup_contact ADD COLUMN wechat VARCHAR(100);
COMMENT ON COLUMN sup_contact.is_main IS '主对接人 (抓包 contacts[].main; 门户登录账号仍走 user_id)';

ALTER TABLE sup_bank_account ADD COLUMN is_default BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN sup_bank_account.is_default IS '默认收款账户 (抓包 accounts[].def)';

-- ---------------------------------------------------------------------
-- ② 项目域: 成员 / 计价按供应商分组+价格区间时间线 / 操作留痕
-- ---------------------------------------------------------------------
ALTER TABLE prj_project ADD COLUMN members JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN prj_project.members IS '项目成员姓名数组 (抓包 projects[].members; insiders 走 insider_count)';

ALTER TABLE prj_pricing ADD COLUMN supplier_id BIGINT;
ALTER TABLE prj_pricing ADD COLUMN ranges JSONB NOT NULL DEFAULT '[]';
ALTER TABLE prj_pricing ADD COLUMN base_done NUMERIC(18,2) NOT NULL DEFAULT 0;
COMMENT ON COLUMN prj_pricing.supplier_id IS '供应商 (抓包 parties[].sup 分组; 序列化输出档案编号 S-xxxx); NULL=客户侧/内部条目';
COMMENT ON COLUMN prj_pricing.ranges IS '价格时间区间 [{ap,ar,from,to,note}] 闭区间日粒度不重叠 (本仓定稿 pricing-ranges); 空=无区间走条目价';
COMMENT ON COLUMN prj_pricing.base_done IS '完成量基线 (日报偏移量, 抓包 baseDone)';

-- 操作留痕形状对齐抓包: projects[].logs {at,act,who,detail} + pricingLogs {at,act,who,target,from,to}
ALTER TABLE prj_change_log ALTER COLUMN field_key DROP NOT NULL;
ALTER TABLE prj_change_log ADD COLUMN action VARCHAR(50);
ALTER TABLE prj_change_log ADD COLUMN target VARCHAR(200);
ALTER TABLE prj_change_log ADD COLUMN detail VARCHAR(500);
COMMENT ON COLUMN prj_change_log.action IS '操作名 (新增供应商/改价/状态等); field_key 逐字段留痕与 action 二选一使用';
COMMENT ON COLUMN prj_change_log.target IS '对象名 (如供应商名, pricingLogs 用)';

-- ---------------------------------------------------------------------
-- ③ 结算域: 申请行编辑位 / 许可中半 / 结算单材料 / 催办留痕
-- ---------------------------------------------------------------------
ALTER TABLE settle_apply_line ADD COLUMN price_edited BOOLEAN NOT NULL DEFAULT FALSE;
ALTER TABLE settle_apply_line ADD COLUMN amount_edited BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN settle_apply_line.price_edited IS '结算取价被手改 (区间预填→人工改价留位, 抓包 priceEdited)';

ALTER TABLE settle_permit ADD COLUMN mid_half BOOLEAN NOT NULL DEFAULT FALSE;
COMMENT ON COLUMN settle_permit.mid_half IS '中款许可 (抓包 permits[].midHalf, 两段结算单第一段)';

ALTER TABLE settle_bill ADD COLUMN inv_files JSONB NOT NULL DEFAULT '[]';
ALTER TABLE settle_bill ADD COLUMN stamp_files JSONB NOT NULL DEFAULT '[]';
ALTER TABLE settle_bill ADD COLUMN pay_note_logs JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN settle_bill.inv_files IS '发票件 [{id,name,size,type,at,by}] (invoice_count 为其张数); stamp_files 盖章件同形';
COMMENT ON COLUMN settle_bill.pay_note_logs IS '打款备注变更留痕 [{who,at,from,to}]';

CREATE TABLE settle_urge_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code       VARCHAR(32)  NOT NULL,               -- UG-001
    month      VARCHAR(10)  NOT NULL,               -- 2026-07 (被催结算月)
    target     VARCHAR(100) NOT NULL,               -- 被催人 (PM/供应商对接人)
    channels   JSONB        NOT NULL DEFAULT '[]',  -- ["站内消息","企业微信"]
    note       VARCHAR(500),
    operator_name VARCHAR(100) NOT NULL,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by BIGINT,
    CONSTRAINT uk_settle_urge_log_code UNIQUE (code)
);
CREATE INDEX idx_settle_urge_log_month ON settle_urge_log (month, created_at DESC);
COMMENT ON TABLE settle_urge_log IS '催办留痕 (催促看板数据源, 抓包 urgeLogs; append-only)';

-- ---------------------------------------------------------------------
-- ④ 合同附件 / 报销发票件 / 银行流水补列
-- ---------------------------------------------------------------------
ALTER TABLE cus_contract ADD COLUMN files JSONB NOT NULL DEFAULT '[]';
ALTER TABLE cus_contract ADD COLUMN project_ids JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN cus_contract.files IS '合同附件 [{id,name,size,type}] (详情抽屉上传)';
COMMENT ON COLUMN cus_contract.project_ids IS '关联项目 id 数组 (多对多, 序列化输出编号)';

ALTER TABLE reim_reimbursement ADD COLUMN inv_files JSONB NOT NULL DEFAULT '[]';
COMMENT ON COLUMN reim_reimbursement.inv_files IS '发票/附件 [{id,name,size,type}] (invoice_count 为其张数)';

ALTER TABLE bank_account ADD COLUMN fmt VARCHAR(50);
ALTER TABLE bank_account ADD COLUMN rule_id BIGINT;
COMMENT ON COLUMN bank_account.fmt IS '对账单格式标识 (抓包 bankAccounts[].fmt)';
COMMENT ON COLUMN bank_account.rule_id IS '默认解析规则 (bank_parse_rule.id; 抓包 rule)';

ALTER TABLE bank_flow ADD COLUMN trade_time TIME;
ALTER TABLE bank_flow ADD COLUMN detail VARCHAR(300);
COMMENT ON COLUMN bank_flow.trade_time IS '交易时刻 (与 trade_date 配对, 抓包 time)';
COMMENT ON COLUMN bank_flow.detail IS '摘要明细 (summary 之外的长文案, 抓包 detail)';

-- ---------------------------------------------------------------------
-- ⑤ 系统配置: 渠道管理 / 自定义工作流
-- ---------------------------------------------------------------------
CREATE TABLE sys_channel (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(100) NOT NULL,
    type        VARCHAR(50),                        -- 渠道类别 (抓包 channels[].type)
    note        VARCHAR(500),
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE, -- state 开关
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE sys_channel IS '获客渠道 (系统配置-渠道管理页签)';

CREATE TABLE sys_workflow (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(32)  NOT NULL,              -- WF-STL (抓包 id)
    name        VARCHAR(100) NOT NULL,
    biz         VARCHAR(50)  NOT NULL,              -- 绑定业务 (结算申请/报销…)
    nodes       JSONB        NOT NULL DEFAULT '[]', -- [{code,n,kind,role,act}] 有序节点
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    created_by  BIGINT,
    updated_at  TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    deleted     BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sys_workflow_code UNIQUE (code)
);
COMMENT ON TABLE sys_workflow IS '自定义工作流 (系统配置-自定义工作流页签; 区别于通用引擎 flow_def)';
