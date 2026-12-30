-- =====================================================================
-- V8__customer.sql — 客户管理基座 (add-customer T1.1, BR-CUS-1~8)
--   * cus_customer 主档 (名称/代号全局唯一 BR-CUS-1/7; 状态停启用 BR-CUS-4)
--   * cus_customer_invoice 开票信息 1:N (≥1 行可空壳, 行内非必填 BR-CUS-3)
--   * cus_customer_log 主档变更留痕 (字段级 old→new, append-only BR-CUS-5)
--   * 菜单/权限点: 客户管理 (BR-CUS-6: 仅授 管理员/商务/商务总监 → 非授权入口隐藏)
--   * 行业字典类型 (BR-CUS-2: 选项由字典管理维护, 整合版未枚举不编造)
--   注: 菜单行随迁移直插, 不写 sys_menu_snapshot (V6 先例; 快照走菜单管理 UI 动作)
-- =====================================================================

CREATE TABLE cus_customer (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          VARCHAR(200) NOT NULL,     -- 客户名称 (BR-CUS-1 唯一)
    code          VARCHAR(50)  NOT NULL,     -- 客户代号 (BR-CUS-7 必填自由文本全局唯一)
    industry      VARCHAR(100),              -- 行业 (BR-CUS-2 字典 customer_industry, 非必填)
    contact_name  VARCHAR(100),              -- 对接人 (非必填)
    contact_phone VARCHAR(50),
    status        SMALLINT      NOT NULL DEFAULT 0,  -- 0 启用 1 停用 (BR-CUS-4 仅停用无物理删)
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_cus_customer_name UNIQUE (name),
    CONSTRAINT uk_cus_customer_code UNIQUE (code)
);
COMMENT ON TABLE cus_customer IS '客户主档 (BR-CUS-6: 授权角色=管理员/商务/商务总监见真档, 其余角色全系统见代号)';
COMMENT ON COLUMN cus_customer.status IS '0 启用 1 停用';

CREATE TABLE cus_customer_invoice (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id  BIGINT        NOT NULL,
    title        VARCHAR(200),              -- 发票抬头 (行内全非必填, BR-CUS-3)
    address      VARCHAR(300),              -- 开票地址
    phone        VARCHAR(50),               -- 开票电话
    bank_name    VARCHAR(200),              -- 开户行
    bank_account VARCHAR(100),              -- 银行账号
    mail_address VARCHAR(300),              -- 邮寄地址
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_cus_customer_invoice ON cus_customer_invoice (customer_id);
COMMENT ON TABLE cus_customer_invoice IS '客户开票信息 (1:N, 同页整单维护 BR-CUS-3)';

CREATE TABLE cus_customer_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id BIGINT       NOT NULL,
    field_key  VARCHAR(50)  NOT NULL,      -- 变更字段 (BR-CUS-5: 操作人/时间/字段/原值→新值)
    old_value  VARCHAR(500),
    new_value  VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_cus_customer_log ON cus_customer_log (customer_id, created_at DESC);
COMMENT ON TABLE cus_customer_log IS '客户主档变更留痕 (append-only, 永不 UPDATE/DELETE)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 客户管理 (顶级直链; 授权 管理员(1)/商务(2)/商务总监(7) — BR-CUS-6 入口隐藏)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (190, 0,   '客户管理', 1, '/customer', 'customer/index', 'customer:list',   20, 0, 0),
    (191, 190, '新增客户', 2, NULL, NULL, 'customer:create', 10, 0, 0),
    (192, 190, '编辑客户', 2, NULL, NULL, 'customer:update', 20, 0, 0),
    (193, 190, '停启用客户', 2, NULL, NULL, 'customer:toggle', 30, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 190), (1, 191), (1, 192), (1, 193),
    (2, 190), (2, 191), (2, 192), (2, 193),
    (7, 190), (7, 191), (7, 192), (7, 193);

-- ---------------------------------------------------------------------
-- 行业字典类型 (BR-CUS-2; 选项由字典管理维护, 整合版未枚举清单)
-- ---------------------------------------------------------------------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
VALUES ('客户行业', 'customer_industry', 0, 'BR-CUS-2: 客户行业数据源 (选项由字典管理维护)');
