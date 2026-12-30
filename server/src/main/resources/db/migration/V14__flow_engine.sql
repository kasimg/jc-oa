-- V14: 通用审批引擎 (t2.1, 对齐 app/assets/js/pages/flow.js; 表结构沿 app 内存模型 JSONB 化)
--   flow_form    审批表单定义 (FM-* 编码; 字段数组: key/label/type/req/opts/ord)
--   flow_def     流程定义 (保存即升版; 节点数组; 实例发起时抄快照, 改动不影响在途)
--   flow_instance 审批实例 (form/nodes 快照 + data + 当前节点会签账 node_approvers/node_passed)
--   flow_record  流转留痕 (提交/通过/驳回/撤回; append-only)
--   划界: 代理/模板库/SLA 催办/落账副作用/附件与引用型字段/leader 审批人/通知联动
--         见 docs/specs/flow-engine.md 差异清单; sla_hours 列预留

CREATE TABLE flow_form (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code        VARCHAR(50)   NOT NULL,     -- FM-XXX (app: FM- 开头大写)
    name        VARCHAR(100)  NOT NULL,
    description VARCHAR(500),
    fields      JSONB         NOT NULL DEFAULT '[]',  -- [{key,label,type,req,opts,ord}]
    status      SMALLINT      NOT NULL DEFAULT 1,     -- 0 启用 1 停用 (app 新建默认停用)
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_flow_form_code UNIQUE (code)
);
COMMENT ON TABLE flow_form IS '审批表单定义 (app flowForms; 字段类型 文本/多行/数字/金额/日期/日期区间/单选/多选)';

CREATE TABLE flow_def (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    form_id    BIGINT      NOT NULL,
    version    INT         NOT NULL,        -- 保存即 +1; 实例挂 version 快照
    nodes      JSONB       NOT NULL,        -- [{name,approverKind,approverValue,mode,act,whenField,whenOp,whenVal,slaHours}]
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT uk_flow_def UNIQUE (form_id, version)
);
COMMENT ON TABLE flow_def IS '流程定义 (app flowDefs; 审批人 kind: role/user; mode: single/all/any; act: pass_reject/pass_only)';

CREATE TABLE flow_instance (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code           VARCHAR(50)   NOT NULL,    -- FI + 36 进制时间戳 (app 同款, 服务端生成)
    form_id        BIGINT        NOT NULL,
    form_code      VARCHAR(50)   NOT NULL,    -- 冗余快照
    form_name      VARCHAR(100)  NOT NULL,
    def_version    INT           NOT NULL,
    nodes          JSONB         NOT NULL,    -- 发起那一刻的流程快照
    node_approvers JSONB         NOT NULL DEFAULT '[]', -- 当前节点合格审批人 username 快照 (会签账)
    node_passed    JSONB         NOT NULL DEFAULT '[]', -- 当前节点已通过者 (会签扣账)
    data           JSONB         NOT NULL DEFAULT '{}',
    title          VARCHAR(200),              -- 摘要 (首字段值截断, app instTitle)
    status         SMALLINT      NOT NULL DEFAULT 0, -- 0 审批中 1 已通过 2 已驳回 3 已撤回
    current_seq    INT           NOT NULL DEFAULT 1, -- 1 起的节点序; 0=无当前节点
    reject_reason  VARCHAR(500),
    initiated_by   BIGINT,
    initiator_name VARCHAR(100)  NOT NULL,
    finished_at    TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_flow_instance_code UNIQUE (code)
);
CREATE INDEX idx_flow_instance_status ON flow_instance (status, current_seq);
CREATE INDEX idx_flow_instance_initiator ON flow_instance (initiated_by, id DESC);
COMMENT ON TABLE flow_instance IS '审批实例 (app flowInsts; 在途单据按发起时快照走完 BR-不变量)';

CREATE TABLE flow_record (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    instance_id    BIGINT       NOT NULL,
    node_name      VARCHAR(100) NOT NULL,
    action         SMALLINT     NOT NULL,     -- 0 提交 1 通过 2 驳回 3 撤回
    operator_id    BIGINT,
    operator_name  VARCHAR(100) NOT NULL,
    on_behalf_of   VARCHAR(100),              -- 代理预留 (本期恒空)
    comment        VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_flow_record ON flow_record (instance_id, id DESC);
CREATE INDEX idx_flow_record_op ON flow_record (operator_id, id DESC);
COMMENT ON TABLE flow_record IS '流转留痕 (app inst.steps; append-only)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 审批中心 (§2.2: 待办/发起全员; 配置仅管理员)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (220, 0,   '审批中心', 1, '/flow', 'flow/index', 'flow:list',   25, 0, 0),
    (221, 220, '发起审批', 2, NULL, NULL, 'flow:create', 10, 0, 0),
    (222, 220, '审批办理', 2, NULL, NULL, 'flow:act',    20, 0, 0),
    (223, 220, '流程配置', 2, NULL, NULL, 'flow:manage', 30, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 220), (1, 221), (1, 222), (1, 223),
    (2, 220), (2, 221), (2, 222),
    (3, 220), (3, 221), (3, 222),
    (5, 220), (5, 221), (5, 222),
    (6, 220), (6, 221), (6, 222),
    (7, 220), (7, 221), (7, 222);
