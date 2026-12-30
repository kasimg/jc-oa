-- V15: 结算链 (t2.2, 对齐 app settle.js; 口径基线 db/04 §2§3 + 07 改造, 本仓 SMALLINT 状态机)
--   settle_payer      打款公司字典 (db/04 payer_entities; 申请表头必选, 结算单甲方)
--   settle_apply      结算申请 (项目×供应商×周期月; 五节点状态机; pay_month 付款月份 BR-STL-16)
--   settle_apply_line 明细 (数据类型×单位 唯一; 定价/金额可覆盖; 奖惩有符号)
--   settle_apply_step 流转留痕 (append-only, 版本)
--   settle_permit     发起结算单申请 (原「生成许可」: 财务按 供应商×周期月, 绑定收款账户)
--   settle_bill       结算单 (付款月份×打款公司聚合; 拆批 mid/end; 补结算)
--   settle_bill_apply 结算单↔申请 (一申请只并一单)
--   settle_bill_log   结算单操作留痕 (append-only)
--   划界: 盖章件/发票附件 + docx、月报、催促通知、parties 联动见 docs/specs/settle-chain.md

CREATE TABLE settle_payer (
    id        BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code      VARCHAR(32)  NOT NULL,
    name      VARCHAR(128) NOT NULL,
    full_name VARCHAR(255) NOT NULL,
    address   VARCHAR(255),
    tel       VARCHAR(64),
    enabled   BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_settle_payer_code UNIQUE (code)
);
COMMENT ON TABLE settle_payer IS '打款公司字典 (db/04 payer_entities; 结算申请表头必选 BR-STL-7)';

CREATE TABLE settle_apply (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         VARCHAR(32)  NOT NULL,
    project_id   BIGINT       NOT NULL,
    project_name VARCHAR(200) NOT NULL,     -- 快照 (列表/单据展示)
    supplier_id  BIGINT       NOT NULL,
    supplier_name VARCHAR(200) NOT NULL,    -- 快照
    period       VARCHAR(7)   NOT NULL,     -- 结算周期 YYYY-MM
    pay_month    VARCHAR(7)   NOT NULL,     -- 付款月份 (聚合口径, ≥ period, BR-STL-16)
    pay_way      SMALLINT     NOT NULL DEFAULT 3, -- 1 月中全付 2 月末全付 3 各半(默认)
    payer_id     BIGINT       NOT NULL,
    payer_name   VARCHAR(128) NOT NULL,     -- 快照
    status       SMALLINT     NOT NULL DEFAULT 0, -- 0 草稿 1 待商务 2 待供应商 3 待总经理 4 待财务 5 已结算 6 已回退
    version      INT          NOT NULL DEFAULT 1,
    amount_total NUMERIC(16,2) NOT NULL DEFAULT 0, -- Σ(金额+奖惩), service 维护
    bonus_total  NUMERIC(16,2) NOT NULL DEFAULT 0,
    remark       VARCHAR(500),
    reject_note  VARCHAR(500),              -- 最近一轮驳回意见
    initiator_name VARCHAR(100) NOT NULL,
    settled_at   TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_settle_apply_code UNIQUE (code)
);
CREATE INDEX idx_settle_apply_sup ON settle_apply (supplier_id, period, status);
CREATE INDEX idx_settle_apply_status ON settle_apply (status);
COMMENT ON TABLE settle_apply IS '结算申请 (五节点: 商务→供应商→总经理→财务→已结算; 驳回一律回发起人 ver+1)';

CREATE TABLE settle_apply_line (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    apply_id   BIGINT        NOT NULL,
    data_type  VARCHAR(100)  NOT NULL,
    unit       VARCHAR(50)   NOT NULL,
    qty        NUMERIC(18,4) NOT NULL DEFAULT 0,
    price      NUMERIC(14,4),               -- 定价(含税), 可空=待定
    amount     NUMERIC(16,2) NOT NULL DEFAULT 0, -- = qty×price, 可覆盖
    bonus      NUMERIC(16,2) NOT NULL DEFAULT 0, -- 奖惩 (奖+/罚-)
    remark     VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_settle_apply_line ON settle_apply_line (apply_id, data_type, unit)
    WHERE deleted = FALSE;
COMMENT ON TABLE settle_apply_line IS '结算明细 (BR-STL-1 同申请内 类型×单位 唯一; qty=0 即不结算)';

CREATE TABLE settle_apply_step (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    apply_id      BIGINT       NOT NULL,
    version       INT          NOT NULL DEFAULT 1,
    node          VARCHAR(50)  NOT NULL,
    action        SMALLINT     NOT NULL,    -- 0 存草稿 1 提交 2 通过 3 驳回 4 撤回 5 重提 6 财务驳回(已结算后)
    operator_name VARCHAR(100) NOT NULL,
    comment       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_settle_apply_step ON settle_apply_step (apply_id, id DESC);
COMMENT ON TABLE settle_apply_step IS '结算申请流转留痕 (BR-STL-5; append-only)';

CREATE TABLE settle_permit (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id  BIGINT      NOT NULL,
    period       VARCHAR(7)  NOT NULL,
    account_id   BIGINT      NOT NULL,      -- sup_bank_account (发起时绑定不可改 BR-PAY-3)
    bank_snapshot  VARCHAR(200) NOT NULL,    -- 账户快照 (结算单带出)
    account_snapshot VARCHAR(100) NOT NULL,
    wait_mode    BOOLEAN     NOT NULL DEFAULT FALSE, -- true=等待延期一起结算 (仅留痕不放行)
    remark       VARCHAR(500),
    granted_by   BIGINT,
    granted_by_name VARCHAR(100) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_settle_permit UNIQUE (supplier_id, period)
);
COMMENT ON TABLE settle_permit IS '发起结算单申请 (原生成许可: 齐套检查后财务发起, 通知供应商生成)';

CREATE TABLE settle_bill (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code           VARCHAR(48)  NOT NULL,    -- SB-YYMM-NNN / -B 补结算
    supplier_id    BIGINT       NOT NULL,
    supplier_name  VARCHAR(200) NOT NULL,
    payer_id       BIGINT       NOT NULL,
    payer_name     VARCHAR(128) NOT NULL,
    pay_month      VARCHAR(7)   NOT NULL,    -- 聚合口径 = 付款月份
    periods        JSONB        NOT NULL DEFAULT '[]', -- 覆盖的结算周期月列表
    amount         NUMERIC(16,2) NOT NULL,
    bonus          NUMERIC(16,2) NOT NULL DEFAULT 0,
    status         SMALLINT     NOT NULL DEFAULT 0, -- 0 待供应商上传确认 1 待财务确认 2 待付款 3 支付成功 4 支付失败 5 已驳回
    is_supplement  BOOLEAN      NOT NULL DEFAULT FALSE,
    agreement_no   VARCHAR(64),
    stamp_count    INT          NOT NULL DEFAULT 0, -- 盖章件份数 (附件设施落地前以份数承载, 差异 #12)
    invoice_count  INT          NOT NULL DEFAULT 0,
    generated_by   BIGINT,
    generated_by_name VARCHAR(100) NOT NULL,
    account_id     BIGINT       NOT NULL,
    bank_snapshot  VARCHAR(200) NOT NULL,
    account_snapshot VARCHAR(100) NOT NULL,
    amount_mid     NUMERIC(16,2) NOT NULL DEFAULT 0,
    amount_end     NUMERIC(16,2) NOT NULL DEFAULT 0,
    batch_note     VARCHAR(255),
    reject_note    VARCHAR(500),
    pay_note       VARCHAR(500),
    paid_at        TIMESTAMPTZ,
    version        INT          NOT NULL DEFAULT 1,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_settle_bill UNIQUE (supplier_id, payer_id, pay_month, is_supplement),
    CONSTRAINT ck_settle_bill_split CHECK (amount_mid + amount_end = amount)
);
CREATE INDEX idx_settle_bill_status ON settle_bill (status, pay_month);
COMMENT ON TABLE settle_bill IS '结算单 (供应商×打款公司×付款月份聚合; 二次生成=补结算; 拆批 BR-STL-16.4)';

CREATE TABLE settle_bill_apply (
    id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bill_id  BIGINT NOT NULL,
    apply_id BIGINT NOT NULL,
    CONSTRAINT uk_settle_bill_apply_apply UNIQUE (apply_id)
);
COMMENT ON TABLE settle_bill_apply IS '结算单↔申请 (仅已结算可并入, 一申请只并一单)';

CREATE TABLE settle_bill_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    bill_id       BIGINT       NOT NULL,
    action        VARCHAR(50)  NOT NULL,
    detail        VARCHAR(500),
    operator_name VARCHAR(100) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_settle_bill_log ON settle_bill_log (bill_id, id DESC);
COMMENT ON TABLE settle_bill_log IS '结算单操作留痕 (生成/上传确认/财务确认/驳回/付款结果; append-only)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 结算管理 (§2.2: 申请=PM/商务; 许可+财务面=财务; 供应商确认=供应商)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (230, 0,   '结算管理', 1, '/settle', 'settle/index', 'settle:list',    35, 0, 0),
    (231, 230, '发起结算申请', 2, NULL, NULL, 'settle:apply',   10, 0, 0),
    (232, 230, '商务审批',     2, NULL, NULL, 'settle:biz',     20, 0, 0),
    (233, 230, '总经理审批',   2, NULL, NULL, 'settle:gm',      30, 0, 0),
    (234, 230, '财务审批/确认', 2, NULL, NULL, 'settle:fin',    40, 0, 0),
    (235, 230, '发起结算单申请', 2, NULL, NULL, 'settle:permit', 50, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 230), (1, 231), (1, 232), (1, 233), (1, 234), (1, 235),
    (2, 230), (2, 231), (2, 232),
    (3, 230), (3, 231),
    (5, 230), (5, 234), (5, 235),
    (6, 230), (6, 231),
    (7, 230), (7, 231), (7, 232);

-- 打款公司种子 (简称来自 db/04 注释明示: 镇江嘉创/毕节嘉创/马鞍山; 全称按「XX嘉创数据服务有限公司」占位由管理维护)
INSERT INTO settle_payer (code, name, full_name, enabled) VALUES
    ('ZJJC', '镇江嘉创', '镇江嘉创数据服务有限公司', TRUE),
    ('BJJC', '毕节嘉创', '毕节嘉创数据服务有限公司', TRUE),
    ('MAS',  '马鞍山',   '马鞍山嘉创数据服务有限公司', TRUE);
