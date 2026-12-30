-- V29: 管理杂项四子域 (t2.13, app admin-misc.js + admin-res.js)
--   A 办公用品库存: admin_stock_item + admin_stock_flow (库存=入-出流水累加, 只增不改)
--   B 用印登记:    admin_seal + admin_seal_log (原件回传状态挂记录: 无需/待/已回传)
--   C 访客登记:    admin_visit (在楼里 = out_at IS NULL, 不存状态字段)
--   D 资源预订:    res_resource + res_booking (同资源同日时间重叠拒绝, 取消保留记录)

CREATE TABLE admin_stock_item (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    cat        VARCHAR(50),
    unit       VARCHAR(20)  NOT NULL,
    safe_qty   INT          NOT NULL DEFAULT 0,
    note       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted    BOOLEAN      NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_admin_stock_item_name ON admin_stock_item (name) WHERE deleted = FALSE;

CREATE TABLE admin_stock_flow (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    item_id    BIGINT      NOT NULL,
    kind       SMALLINT    NOT NULL,             -- 1 入库 2 领用 3 报损 4 盘点调整
    qty        INT         NOT NULL CHECK (qty > 0),
    who        VARCHAR(100),                     -- 领用/报损必填
    price      NUMERIC(12,2) NOT NULL DEFAULT 0, -- 仅入库 (不做加权成本, 只报入库累计)
    supplier   VARCHAR(100),
    note       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_admin_stock_flow_item ON admin_stock_flow (item_id);

CREATE TABLE admin_seal (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(100) NOT NULL,
    keeper     VARCHAR(100),
    state      SMALLINT    NOT NULL DEFAULT 1,   -- 1 启用 2 停用
    note       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);

CREATE TABLE admin_seal_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    seal_id    BIGINT      NOT NULL,
    use_at     DATE        NOT NULL,
    doc_name   VARCHAR(200) NOT NULL,
    copies     INT         NOT NULL DEFAULT 1,
    by_name    VARCHAR(100),
    flow_no    VARCHAR(50),
    need_back  BOOLEAN     NOT NULL DEFAULT TRUE, -- FALSE=无需回传
    back_at    TIMESTAMPTZ,                        -- NULL 且 need_back=待回传
    note       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_admin_seal_log_seal ON admin_seal_log (seal_id);

CREATE TABLE admin_visit (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    guest      VARCHAR(200) NOT NULL,             -- 来访单位与人员
    n          INT         NOT NULL DEFAULT 1,
    host       VARCHAR(100),
    in_at      TIMESTAMPTZ NOT NULL DEFAULT now(),
    out_at     TIMESTAMPTZ,                       -- NULL=在楼里
    out_by     VARCHAR(100),
    flow_no    VARCHAR(50),
    reason     VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);

CREATE TABLE res_resource (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    kind       VARCHAR(20)  NOT NULL,             -- 1 会议室 2 车辆
    name       VARCHAR(100) NOT NULL,
    spec       VARCHAR(200),
    place      VARCHAR(100),
    ord        INT         NOT NULL DEFAULT 0,
    state      SMALLINT    NOT NULL DEFAULT 1,   -- 1 启用 2 停用
    note       VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_res_resource_name ON res_resource (name) WHERE deleted = FALSE;

CREATE TABLE res_booking (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    resource_id BIGINT      NOT NULL,
    book_date  DATE        NOT NULL,
    start_hm   VARCHAR(5)  NOT NULL,              -- HH:mm (8:00~20:00 窗口)
    end_hm     VARCHAR(5)  NOT NULL,
    title      VARCHAR(200) NOT NULL,
    booker     VARCHAR(100),
    note       VARCHAR(500),
    state      SMALLINT    NOT NULL DEFAULT 0,    -- 0 有效 1 已取消
    cancel_by  VARCHAR(100),
    cancel_at  TIMESTAMPTZ,
    cancel_why VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_res_booking_res_date ON res_booking (resource_id, book_date);

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (330, 0, '办公用品',   1, '/admin/stock', 'admin/stock', 'admin:stock', 70, 0, 0),
    (331, 0, '用印登记',   1, '/admin/seal',  'admin/seal',  'admin:seal',  71, 0, 0),
    (332, 0, '访客登记',   1, '/admin/visit', 'admin/visit', 'admin:visit', 72, 0, 0),
    (333, 0, '会议室预订', 1, '/res',         'res/index',   'admin:book',  73, 0, 0),
    (334, 333, '资源维护', 2, NULL, NULL, 'admin:res', 10, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 330), (1, 331), (1, 332), (1, 333), (1, 334),
    (5, 333), (6, 333), (9, 333),
    (2, 333), (3, 333), (7, 333), (8, 333), (10, 333);
