-- =====================================================================
-- V6__msg_notice.sql — 消息基座/模板/公告 (scaffold-msg-notice T1.1)
--   * sys_message 消息主表 (append-only: 已发送正文永不回溯, BR-MSG-10-5)
--   * sys_message_status 接收侧状态 (已读/软删; 软删仅隐藏, 库中留档 §3.6.4)
--   * sys_msg_template 模板 (BR-MSG-10: 标题+正文+变量白名单; default_* 为恢复默认源)
--   * sys_msg_template_log 编辑留痕 (append-only)
--   * 种子: 10 类默认模板 (BR-MSG-10-1; payment_success 含 {金额}, BR-MSG-13)
-- =====================================================================

CREATE TABLE sys_message (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    msg_type    VARCHAR(50)   NOT NULL,      -- 模板 key (approval_todo / payment_success ...)
    category    SMALLINT      NOT NULL DEFAULT 0,   -- 0 普通 1 催类 (BR-MSG-12 气泡范围)
    title       VARCHAR(200)  NOT NULL,
    content     TEXT,
    jump_url    VARCHAR(255),                -- 点击跳转 (审批待办操作页等)
    receiver_id BIGINT        NOT NULL,
    sender_id   BIGINT,                      -- NULL = 系统触发
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_sys_message_receiver ON sys_message (receiver_id, created_at DESC, id DESC);
COMMENT ON TABLE sys_message IS '站内消息 (append-only: 永不 UPDATE/DELETE)';

CREATE TABLE sys_message_status (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    message_id  BIGINT        NOT NULL,
    user_id     BIGINT        NOT NULL,
    read_at     TIMESTAMPTZ,
    hidden_at   TIMESTAMPTZ,
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by  BIGINT,
    updated_at  TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted     BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sys_message_status UNIQUE (message_id, user_id)
);
COMMENT ON TABLE sys_message_status IS '消息接收侧状态 (已读/软删; 软删仅隐藏不物理删)';

CREATE TABLE sys_msg_template (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    msg_type      VARCHAR(50)  NOT NULL,
    name          VARCHAR(50)  NOT NULL,
    title_tpl     VARCHAR(200) NOT NULL,
    content_tpl   TEXT         NOT NULL,
    default_title VARCHAR(200) NOT NULL,
    default_content TEXT       NOT NULL,
    variables     JSONB        NOT NULL,     -- 变量白名单 (数组), 不可自造
    status        SMALLINT     NOT NULL DEFAULT 0,
    remark        VARCHAR(500),
    created_by    BIGINT,
    created_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ  NOT NULL DEFAULT now(),
    deleted       BOOLEAN      NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_sys_msg_template UNIQUE (msg_type)
);
COMMENT ON TABLE sys_msg_template IS '消息模板 (BR-MSG-10; 保存即时生效, 已发送不回溯)';

CREATE TABLE sys_msg_template_log (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    template_id BIGINT        NOT NULL,
    action      VARCHAR(20)   NOT NULL,     -- update/restore
    old_title   VARCHAR(200),
    old_content TEXT,
    new_title   VARCHAR(200),
    new_content TEXT,
    created_by  BIGINT,
    created_at  TIMESTAMPTZ   NOT NULL DEFAULT now()
);
COMMENT ON TABLE sys_msg_template_log IS '模板编辑留痕 (append-only; 操作人/时间/原文/新文)';

-- ---------------------------------------------------------------------
-- 10 类默认模板种子 (变量白名单预置; 付款成功 {金额} = BR-MSG-13)
-- ---------------------------------------------------------------------
INSERT INTO sys_msg_template (msg_type, name, title_tpl, content_tpl, default_title, default_content, variables, remark) VALUES
    ('approval_todo',     '审批待办',       '{流程名}待审批',   '{发起人}提交的{流程名}待您审批, 请及时处理。', '{流程名}待审批', '{发起人}提交的{流程名}待您审批, 请及时处理。', '["流程名","发起人"]', '点击跳转审批操作页'),
    ('settle_rejected',   '结算单驳回',     '结算单被驳回',     '{结算单号}已被驳回, 驳回意见: {意见}。', '结算单被驳回', '{结算单号}已被驳回, 驳回意见: {意见}。', '["结算单号","意见"]', ''),
    ('supplier_confirm',  '供应商确认待办', '待确认事项',       '项目{项目名}有待您确认的事项, 请及时处理。', '待确认事项', '项目{项目名}有待您确认的事项, 请及时处理。', '["项目名"]', ''),
    ('license_notice',    '生成许可通知',   '生成许可已生成',   '项目{项目名}的生成许可已生成。', '生成许可已生成', '项目{项目名}的生成许可已生成。', '["项目名"]', ''),
    ('payment_success',   '付款成功',       '付款成功通知',     '结算单{结算单号}已完成付款, 金额 {金额} 元。', '付款成功通知', '结算单{结算单号}已完成付款, 金额 {金额} 元。', '["结算单号","金额"]', 'BR-MSG-13: {金额}=结算单总额'),
    ('overdue_collect',   '超期催收',       '超期催收提醒',     '{结算单号}已超期 {天数} 天, 请尽快处理。', '超期催收提醒', '{结算单号}已超期 {天数} 天, 请尽快处理。', '["结算单号","天数"]', ''),
    ('urge',              '催促/催办',      '催办提醒',         '{事项}需要您关注处理。', '催办提醒', '{事项}需要您关注处理。', '["事项"]', '催类消息 (category=1, BR-MSG-12 气泡范围)'),
    ('material_expire',   '材料到期提醒',   '材料到期提醒',     '项目{项目名}的材料「{材料名}」即将到期。', '材料到期提醒', '项目{项目名}的材料「{材料名}」即将到期。', '["项目名","材料名"]', ''),
    ('contract_expire',   '合同到期提醒',   '合同到期提醒',     '合同「{合同名}」即将到期, 请关注续签。', '合同到期提醒', '合同「{合同名}」即将到期, 请关注续签。', '["合同名"]', ''),
    ('notice_broadcast',  '公告群发',       '{公告标题}',       '{公告内容}', '{公告标题}', '{公告内容}', '["公告标题","公告内容"]', 'BR-MSG-3: 仅管理员可发');

-- ---------------------------------------------------------------------
-- 菜单/权限点: 消息中心 (登录即可, 无权限点) + 模板管理 (管理员) + 授权
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (170, 100, '消息模板管理', 1, '/system/msg-template', 'system/msg-template/index', 'system:msgtemplate:list', 70, 0, 0),
    (171, 170, '编辑模板',     2, NULL, NULL, 'system:msgtemplate:update', 10, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES (1, 170), (1, 171);
