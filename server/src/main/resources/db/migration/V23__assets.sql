-- V23: 固定资产 (t2.8, 对齐 app assets.js v31 一物一码; 与 v27 物资台账是两个模型)
--   asset_item  单件台账 (编号贴机器不可改; 不算折旧只记原值)
--   asset_log   流转记录 (append-only 只增不改; 持有人与状态由记录算出, 不存字段)
--   划界: 离职未归还联动随 t3.1 人事链 (持有人对 sys_user 昵称近似); 不做折旧。
--   见 docs/specs/assets.md

CREATE TABLE asset_item (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(32)   NOT NULL, -- AS0007 贴在机器上, 建档后不可改
    name        VARCHAR(200)  NOT NULL,
    cat         VARCHAR(32)   NOT NULL, -- 类别 (电脑/工牌/门禁卡/U盾/手机/其他)
    model       VARCHAR(200),
    sn          VARCHAR(128),
    buy_on      DATE,
    price       NUMERIC(16,2),          -- 原值, 不算折旧
    warranty_to DATE,
    place       VARCHAR(200),           -- 在库存放地
    note        VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_asset_item_code UNIQUE (code)
);
COMMENT ON TABLE asset_item IS '固定资产单件台账 (v31): 一物一码; 报废/丢失为终态由流转算出';

CREATE TABLE asset_log (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    asset_code VARCHAR(32)   NOT NULL,
    kind       SMALLINT      NOT NULL, -- 1 领用 2 归还 3 调拨 4 送修 5 修复 6 报废 7 丢失 8 盘点
    who        VARCHAR(100),           -- 对方 / 领用人
    from_holder VARCHAR(100),          -- 原持有人
    note       VARCHAR(500),
    operator_name VARCHAR(100) NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_asset_log ON asset_log (asset_code, id DESC);
COMMENT ON TABLE asset_log IS '资产流转记录 (append-only 只增不改, 记错记一笔反向); 持有人/状态由它算出';

-- ---------------------------------------------------------------------
-- 菜单/权限: 固定资产 (行政/财务/管理员; 员工自助看名下随 t2.11)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (280, 0, '固定资产', 1, '/asset', 'asset/index', 'finance:asset', 50, 0, 0),
    (281, 280, '资产编辑', 2, NULL, NULL, 'finance:assetEdit', 10, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 280), (1, 281),
    (5, 280), (5, 281),
    (9, 280);
