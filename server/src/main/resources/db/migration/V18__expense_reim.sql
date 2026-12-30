-- V18: 费用与报销 (t2.5, 对齐 app expense.js/reim.js; 口径基线 db/11 v7 + db/17 v14, 本仓 BIGINT IDENTITY)
--   exp_node          支出分类树 (无限层级, E9 其他=系统条目; 守卫在 service 层)
--   exp_note_map      备注映射 (唯一 note→node, 左匹配建议用, 消费方 t2.6)
--   co_account        公司账户 (普通/还款, BR-ACT-1/2) + co_account_log
--   cost_hook(+log)   单据分类挂点 (settle/salary, 调整留痕不重算存量 BR-EXP-10)
--   reim_reimbursement 报销单 (v7 原生流程: 发起→财务定档→总经理→待付款; 企微废止)
--   reim_log/reim_proj_log 留痕 (append-only)
--   划界: 存量补认/核销/成本台账/付款待办/打款回写随 t2.6; 发票以份数承载 (附件域 defer)。
--   见 docs/specs/expense-reim.md

CREATE TABLE exp_node (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code       VARCHAR(32)   NOT NULL, -- E1 / E1-1 / E9 (沿用 app 语义 id)
    parent_id  BIGINT,
    name       VARCHAR(64)   NOT NULL,
    enabled    BOOLEAN       NOT NULL DEFAULT TRUE,
    is_system  BOOLEAN       NOT NULL DEFAULT FALSE, -- 「其他」BR-EXP-4
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_exp_node_code UNIQUE (code)
);
CREATE UNIQUE INDEX uk_exp_node_sibling ON exp_node (COALESCE(parent_id, 0), name);
COMMENT ON TABLE exp_node IS '支出分类树 (BR-EXP-1~6): 层级不设限; 第一层=原成本五分类+其他; 两职同源=报销用途';

INSERT INTO exp_node (code, parent_id, name, enabled, is_system) VALUES
    ('E1', NULL, '生产成本-人工成本', TRUE, FALSE),
    ('E2', NULL, '生产成本-项目成本', TRUE, FALSE),
    ('E3', NULL, '生产成本-管理成本', TRUE, FALSE),
    ('E4', NULL, '财务成本',          TRUE, FALSE),
    ('E5', NULL, '税费成本',          TRUE, FALSE),
    ('E9', NULL, '其他',              TRUE, TRUE);

INSERT INTO exp_node (code, parent_id, name) VALUES
    ('E1-1',   (SELECT id FROM exp_node WHERE code = 'E1'), '工资'),
    ('E1-2',   (SELECT id FROM exp_node WHERE code = 'E1'), '社保'),
    ('E1-3',   (SELECT id FROM exp_node WHERE code = 'E1'), '公积金'),
    ('E2-1',   (SELECT id FROM exp_node WHERE code = 'E2'), '标注服务费'),
    ('E2-2',   (SELECT id FROM exp_node WHERE code = 'E2'), '技术服务费'),
    ('E2-3',   (SELECT id FROM exp_node WHERE code = 'E2'), '采集服务费'),
    ('E2-4',   (SELECT id FROM exp_node WHERE code = 'E2'), '外协采购'),
    ('E3-1',   (SELECT id FROM exp_node WHERE code = 'E3'), '房租'),
    ('E3-2',   (SELECT id FROM exp_node WHERE code = 'E3'), '水电'),
    ('E3-2-1', (SELECT id FROM exp_node WHERE code = 'E3-2'), '电费'),
    ('E3-2-2', (SELECT id FROM exp_node WHERE code = 'E3-2'), '水费'),
    ('E3-3',   (SELECT id FROM exp_node WHERE code = 'E3'), '物业'),
    ('E3-4',   (SELECT id FROM exp_node WHERE code = 'E3'), '办公采购'),
    ('E3-5',   (SELECT id FROM exp_node WHERE code = 'E3'), '差旅费'),
    ('E3-6',   (SELECT id FROM exp_node WHERE code = 'E3'), '业务招待'),
    ('E4-1',   (SELECT id FROM exp_node WHERE code = 'E4'), '手续费'),
    ('E4-2',   (SELECT id FROM exp_node WHERE code = 'E4'), '贷款利息'),
    ('E5-1',   (SELECT id FROM exp_node WHERE code = 'E5'), '增值税'),
    ('E5-2',   (SELECT id FROM exp_node WHERE code = 'E5'), '附加税'),
    ('E5-3',   (SELECT id FROM exp_node WHERE code = 'E5'), '企业所得税');

CREATE TABLE exp_note_map (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    note       VARCHAR(64)   NOT NULL,
    node_id    BIGINT        NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT uk_exp_note UNIQUE (note)
);
COMMENT ON TABLE exp_note_map IS '备注映射 (BR-EXP-3): 只作无单据补认建议不自动落库; 左匹配取最长命中 (消费方 t2.6)';

INSERT INTO exp_note_map (note, node_id)
SELECT v.note, n.id FROM (VALUES
    ('工资', 'E1-1'), ('服务费', 'E2-1'), ('费用报销', 'E3'), ('技术服务费', 'E2-2'),
    ('差旅费报销', 'E3-5'), ('房租', 'E3-1'), ('电费', 'E3-2-1'), ('水费', 'E3-2-2'),
    ('物业', 'E3-3'), ('手续费', 'E4-1')
) AS v(note, code)
JOIN exp_node n ON n.code = v.code;

CREATE TABLE co_account (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    payer      VARCHAR(32)   NOT NULL, -- 公司主体 (镇江嘉创/毕节嘉创/马鞍山)
    bank       VARCHAR(64)   NOT NULL,
    acct_no    VARCHAR(64)   NOT NULL,
    kind       SMALLINT      NOT NULL, -- 1 普通账户 2 还款账户
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_co_account_no UNIQUE (acct_no),
    CONSTRAINT ck_co_account_kind CHECK (kind IN (1, 2))
);
COMMENT ON TABLE co_account IS '公司账户 (BR-ACT-1/2): 主体全覆盖; 还款账户=贷款流水识别锚点 (消费方 t2.6)';

CREATE TABLE co_account_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    account_id    BIGINT        NOT NULL,
    detail        VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_co_account_log ON co_account_log (account_id, id DESC);
COMMENT ON TABLE co_account_log IS '公司账户变更留痕 (append-only: 操作人/字段/原值→新值)';

CREATE TABLE cost_hook (
    hook_key   VARCHAR(16)   NOT NULL PRIMARY KEY, -- settle 结算 / salary 工资
    node_id    BIGINT        NOT NULL,
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    CONSTRAINT ck_cost_hook_key CHECK (hook_key IN ('settle', 'salary'))
);
COMMENT ON TABLE cost_hook IS '单据分类挂点 (BR-EXP-10): 配置项非硬编码; 调整留痕不重算存量台账';

CREATE TABLE cost_hook_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    hook_key      VARCHAR(16)   NOT NULL,
    from_code     VARCHAR(32),
    to_code       VARCHAR(32),
    what          VARCHAR(500)  NOT NULL,
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_cost_hook_log ON cost_hook_log (created_at DESC);

INSERT INTO cost_hook (hook_key, node_id) VALUES
    ('settle',  (SELECT id FROM exp_node WHERE code = 'E2-4')),
    ('salary',  (SELECT id FROM exp_node WHERE code = 'E1-1'));

CREATE TABLE reim_reimbursement (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code          VARCHAR(32)   NOT NULL, -- BX-YYMM-NNN
    user_id       BIGINT        NOT NULL,
    person_name   VARCHAR(100)  NOT NULL, -- 快照
    dept          VARCHAR(100),
    amount        NUMERIC(16,2) NOT NULL,
    reason        VARCHAR(500)  NOT NULL,
    fee_type      SMALLINT      NOT NULL DEFAULT 2, -- 1 项目费用 2 非项目费用
    project_id    BIGINT,
    project_name  VARCHAR(200), -- 快照
    node_id       BIGINT,             -- 用途 (财务定档 BR-REIM-4)
    pay_note      VARCHAR(64),        -- 打款备注 (字典, 须含单号供流水反查)
    state         SMALLINT      NOT NULL DEFAULT 0, -- 0 待财务 1 待总经理 2 待付款 3 已付款 4 已驳回
    invoice_count INT           NOT NULL DEFAULT 0, -- BR-REIM-3 发票必填 (份数承载, 附件域后换挂)
    paid_on       DATE,               -- t2.6 打款回写 (只读)
    ver           INT           NOT NULL DEFAULT 1,
    reject_note   VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_reim_code UNIQUE (code),
    CONSTRAINT ck_reim_amount CHECK (amount > 0)
);
CREATE INDEX idx_reim_state ON reim_reimbursement (state, user_id);
COMMENT ON TABLE reim_reimbursement IS '报销单 (v7 原生流程, 企微废止): 双时点口径 审批通过=归属确认, 打款+核销=计入';

CREATE TABLE reim_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reim_id       BIGINT        NOT NULL,
    action        VARCHAR(30)   NOT NULL, -- APPLY/REDO/FINANCE/PATCH/GM/REJECT
    detail        VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_reim_log ON reim_log (reim_id, id DESC);
COMMENT ON TABLE reim_log IS '报销流程留痕 (append-only)';

CREATE TABLE reim_proj_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    reim_id       BIGINT        NOT NULL,
    from_text     VARCHAR(200),
    to_text       VARCHAR(200),
    why           VARCHAR(500)  NOT NULL, -- BR-REIM-9 改关联项目必填备注
    operator_name VARCHAR(100)  NOT NULL,
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_reim_proj_log ON reim_proj_log (reim_id, id DESC);
COMMENT ON TABLE reim_proj_log IS '报销关联项目修改留痕 (append-only; 项目↔非项目互转也算改)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 支出分类+公司账户=财务; 报销发起=全员除供应商; 财务审批=财务; 总经理审批=总经办
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (250, 0,   '支出分类',      1, '/finance/expense',   'finance/expense',   'finance:expTree',    43, 0, 0),
    (251, 250, '备注映射',      2, NULL, NULL, 'finance:expMap',     10, 0, 0),
    (252, 250, '挂点调整',      2, NULL, NULL, 'finance:expHook',    20, 0, 0),
    (253, 0,   '报销管理',      1, '/finance/reim',      'finance/reim',      'finance:reim',       44, 0, 0),
    (254, 253, '发起/重提',     2, NULL, NULL, 'finance:reimApply',  10, 0, 0),
    (255, 253, '财务审批',      2, NULL, NULL, 'finance:reimFin',    20, 0, 0),
    (256, 253, '总经理审批',    2, NULL, NULL, 'finance:reimGm',     30, 0, 0),
    (257, 0,   '公司账户',      1, '/finance/co-account','finance/co-account','finance:coacct',     45, 0, 0),
    (258, 257, '账户维护',      2, NULL, NULL, 'finance:coacctEdit', 10, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 250), (1, 251), (1, 252), (1, 253), (1, 254), (1, 255), (1, 256), (1, 257), (1, 258),
    (5, 250), (5, 251), (5, 252), (5, 253), (5, 254), (5, 255),             (5, 257), (5, 258),
    (8, 253), (8, 254), (8, 256),
    (2, 253), (2, 254),
    (3, 253), (3, 254),
    (6, 253), (6, 254),
    (7, 253), (7, 254),
    (10, 253), (10, 254);
-- 角色 9 员工同为企业发起人, 由 V4 语义含全部员工; 显式补发
INSERT INTO sys_role_menu (role_id, menu_id) VALUES (9, 253), (9, 254);
