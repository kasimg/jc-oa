-- =====================================================================
-- V9__supplier.sql — 供应商核心面 (add-supplier-core T1.1, BR-SUP-1~19)
--   * sup_supplier 主档 (名称唯一 BR-SUP-1; 企业信用代码/个人证件号唯一 BR-SUP-2;
--     境外仅标志 BR-SUP-8; 有效期日期字段预留 BR-SUP-17)
--   * sup_contact 联系人 ≥2 (BR-SUP-12), 主对接人有且仅有一条 (BR-SUP-14, partial unique),
--     手机号唯一=登录账号 (BR-SUP-6/19)
--   * sup_bank_account 收款账户全局单条 (BR-SUP-18), 账号密文存储
--   * sup_change_log 变更留痕 append-only (BR-SUP-5)
--   * 菜单 200~203 授权 管理员(1)/商务(2) (§2.2 权限矩阵: 主档维护=商务+管理员)
--   * 字典: 团队分类 (选项由字典管理维护, 整合版未枚举); 证件类型 (身份证/护照, 整合版明示+可扩)
--   划界: 附件类字段 (营业执照/信用报告/法人身份证/基地展示/完税凭证) 随
--         add-supplier-attachments (文件存储选型待用户决策); 合同/自助随 P3 引擎
-- =====================================================================

CREATE TABLE sup_supplier (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name               VARCHAR(200)  NOT NULL,     -- 供应商名称 (BR-SUP-1 唯一)
    team_type          SMALLINT      NOT NULL,     -- 1 企业 2 个人 (条件必填驱动)
    overseas           BOOLEAN       NOT NULL DEFAULT FALSE,  -- BR-SUP-8: 仅标志不联动
    category           VARCHAR(100)  NOT NULL,     -- 团队分类 (字典 supplier_category)
    legal_name         VARCHAR(100),               -- 法人姓名 (企业必填, 个人隐藏)
    id_card_no         VARCHAR(50),                -- 法人身份证号 (企业必填, OCR 回填目标)
    register_country   VARCHAR(50),                -- 注册地址 国/省/市 (三级联动数据源未定, 暂自由文本)
    register_province  VARCHAR(50),
    register_city      VARCHAR(50),
    register_address   VARCHAR(300)  NOT NULL,     -- 注册详细地址
    registered_capital NUMERIC(12,2) NOT NULL,     -- 注册资金(万)
    office_country     VARCHAR(50),                -- 办公地址 国/省/市
    office_province    VARCHAR(50),
    office_city        VARCHAR(50),
    office_address     VARCHAR(300)  NOT NULL,     -- 办公详细地址
    founded_on         DATE          NOT NULL,     -- 成立时间
    first_coop_on      DATE,                       -- 首次合作时间 (默认空)
    revenue_share_pct  NUMERIC(5,2)  NOT NULL,     -- 近一年合作收入占比 (%)
    last_year_revenue  NUMERIC(14,2),              -- 上年度营收 (非必填)
    credit_code        VARCHAR(50),                -- 统一社会信用代码 (企业必填唯一)
    license_expiry     DATE,                       -- 营业执照有效期 (企业必填; BR-SUP-17 预留)
    vat_rate           SMALLINT      NOT NULL,     -- 开票税点 13/9/6/3/1
    special_invoice    BOOLEAN       NOT NULL,     -- 是否可开专票
    coop_agreement     BOOLEAN       NOT NULL,     -- 是否签署合作协议
    tax_credit_level   VARCHAR(20),                -- 纳税信用级别 (非必填)
    person_id_type     VARCHAR(30)   NOT NULL,     -- 负责人证件类型 (字典 id_card_type)
    person_id_no       VARCHAR(50)   NOT NULL,     -- 负责人证件号码 (个人唯一; 个人类型=本人证件)
    person_id_expiry   DATE          NOT NULL,     -- 负责人证件有效期 (BR-SUP-17 预留)
    status             SMALLINT      NOT NULL DEFAULT 0,
    remark             VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sup_supplier_name UNIQUE (name),
    CONSTRAINT uk_sup_supplier_credit_code UNIQUE (credit_code),
    CONSTRAINT ck_sup_supplier_team_type CHECK (team_type IN (1, 2)),
    CONSTRAINT ck_sup_supplier_vat_rate CHECK (vat_rate IN (13, 9, 6, 3, 1))
);
-- BR-SUP-2: 个人按负责人证件号码唯一 (企业不唯一 — 法人证件号可跨企业重复)
CREATE UNIQUE INDEX uk_sup_supplier_person_id ON sup_supplier (person_id_no) WHERE team_type = 2 AND deleted = FALSE;
COMMENT ON TABLE sup_supplier IS '供应商主档 (§2.2: 维护=商务+管理员; 附件类字段随 add-supplier-attachments)';
COMMENT ON COLUMN sup_supplier.status IS '0 启用 1 停用';

CREATE TABLE sup_contact (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id  BIGINT       NOT NULL,
    name         VARCHAR(100) NOT NULL,
    position     VARCHAR(100),
    phone        VARCHAR(20)  NOT NULL,   -- 登录账号 = 手机号 (BR-SUP-19); 唯一 (BR-SUP-6)
    email        VARCHAR(100),            -- 格式校验, 非必填
    contact_role SMALLINT     NOT NULL DEFAULT 3,  -- 1 主对接人 2 备用 3 普通
    user_id      BIGINT,                  -- 对应 sys_user 账号 (BR-SUP-19)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_sup_contact_role CHECK (contact_role IN (1, 2, 3))
);
-- BR-SUP-6: 手机号唯一 (仅生效行; 逻辑删行不挡同供应商整单替换重建);
-- 跨供应商全局唯一另由 sys_user.username 唯一 + service 预检兜底 (每联系人必有账号)
CREATE UNIQUE INDEX uk_sup_contact_phone ON sup_contact (phone) WHERE deleted = FALSE;
CREATE UNIQUE INDEX uk_sup_contact_primary ON sup_contact (supplier_id) WHERE contact_role = 1 AND deleted = FALSE;
COMMENT ON TABLE sup_contact IS '供应商联系人 (≥2 条 BR-SUP-12; 主对接人有且仅有一条 BR-SUP-14; 每人一系统账号 BR-SUP-19)';

CREATE TABLE sup_bank_account (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id    BIGINT       NOT NULL,
    bank_name      VARCHAR(200) NOT NULL,   -- 收款银行
    branch_no      VARCHAR(50)  NOT NULL,   -- 银行行号 (必填)
    account_no_enc VARCHAR(500) NOT NULL,   -- 收款人账号 (AES/GCM 密文, BR-SUP-18 加密存储)
    account_name   VARCHAR(100) NOT NULL,   -- 开户名
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_sup_bank_account ON sup_bank_account (supplier_id) WHERE deleted = FALSE;
COMMENT ON TABLE sup_bank_account IS '供应商收款账户 (全局单条 BR-SUP-18; 账号加密存储/脱敏展示)';

CREATE TABLE sup_change_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    supplier_id BIGINT       NOT NULL,
    field_key   VARCHAR(50)  NOT NULL,
    old_value   VARCHAR(500),
    new_value   VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_sup_change_log ON sup_change_log (supplier_id, created_at DESC);
COMMENT ON TABLE sup_change_log IS '供应商主档变更留痕 (BR-SUP-5 商务直接生效留档; append-only)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 供应商管理 (顶级直链; §2.2 矩阵 → 管理员(1)/商务(2))
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (200, 0,   '供应商管理', 1, '/supplier', 'supplier/index', 'supplier:list',   30, 0, 0),
    (201, 200, '新增供应商', 2, NULL, NULL, 'supplier:create', 10, 0, 0),
    (202, 200, '编辑供应商', 2, NULL, NULL, 'supplier:update', 20, 0, 0),
    (203, 200, '停启用供应商', 2, NULL, NULL, 'supplier:toggle', 30, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 200), (1, 201), (1, 202), (1, 203),
    (2, 200), (2, 201), (2, 202), (2, 203);

-- ---------------------------------------------------------------------
-- 字典种子: 团队分类 (选项由字典管理维护, 整合版未枚举不编造);
-- 证件类型 (整合版明示 身份证/护照, 可扩)
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('团队分类', 'supplier_category', 0, 'BR-SUP §3.3.3 团队分类数据源 (选项由字典管理维护)');

INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('证件类型', 'id_card_type', 0, '负责人证件类型 (身份证/护照, 可扩)');

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort) VALUES
    ('id_card_type', '身份证', '身份证', 10),
    ('id_card_type', '护照', '护照', 20);
