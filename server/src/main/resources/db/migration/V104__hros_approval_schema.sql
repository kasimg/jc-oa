-- =====================================================================
-- V104__hros_approval_schema.sql — hros 复刻三期「审批」自研轻量审批流引擎首刀
--   * hros_approval_form   单据主表: 类型内置枚举 (对齐原站 type 字典码 9请假/10公出(原站词面「外出」)/12加班),
--                          状态机 1审批中 → 2已通过 / 3已驳回 / 4已撤销 (原站 6通过后撤销/7已删除/10已支付 一期不做)。
--                          无草稿态 —— 提交即进审批中 (偏离登记见 approval.md 回填)。
--   * hros_approval_step   逐级审批链节点: seq 1..N 顺序单签 (原站会签/或签/加签/转交/抄送/条件分支 一期全不做),
--                          action 码对齐原站 timeline op_type (2同意/3拒绝), null = 未处理。
--   派生列 current_step_id / current_approver_user_id 由写侧同事务维护 (待我审批读侧零 join,
--   对齐 personnel 分页走单表 wrapper 的先例; 链条语义唯一真值仍是 step 表, 派生列坏了可重算)。
--   duration_days = 假期余额/考勤联动预留列 (一期不计算不消费, 见 ApprovalFormEntity 注释)。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102);
--         申请人/审批人引用 sys_user.id (V1 用户体系, 不造平行用户表)。
-- =====================================================================

CREATE TABLE hros_approval_form (
    id                       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    form_type                SMALLINT NOT NULL CHECK (form_type IN (9, 10, 12)), -- 9请假/10公出/12加班
    status                   SMALLINT NOT NULL DEFAULT 1 CHECK (status IN (1, 2, 3, 4)), -- 1审批中/2通过/3驳回/4撤销
    applicant_user_id        BIGINT   NOT NULL,             -- sys_user.id (会话解析, 禁前端传)
    reason                   VARCHAR(500) NOT NULL,         -- 申请事由
    start_date               DATE     NOT NULL,             -- 起始日 (请假/加班=起, 公出=唯一必填日期)
    end_date                 DATE,                          -- 结束日 (公出可空 = 单日; 请假/加班写侧必填)
    duration_days            DECIMAL(6, 2),                 -- 时长留痕列 (假期余额联动后置, 一期恒 NULL)
    current_step_id          BIGINT,                        -- 当前待处理节点 (终态置 NULL)
    current_approver_user_id BIGINT,                        -- 当前应处理人 (待我审批单表筛选位)
    undo_reason              VARCHAR(50),                   -- 撤销原因 (原站 ≤50 字口径)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_approval_todo ON hros_approval_form (status, current_approver_user_id)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_approval_applicant ON hros_approval_form (applicant_user_id);
COMMENT ON TABLE hros_approval_form IS '审批单据主表 (状态机 1→2/3/4, 软删; 派生当前节点列由写侧维护)';

CREATE TABLE hros_approval_step (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    form_id          BIGINT       NOT NULL,                 -- hros_approval_form
    seq              SMALLINT     NOT NULL CHECK (seq BETWEEN 1 AND 10), -- 逐级顺序 1..N
    approver_user_id BIGINT       NOT NULL,                 -- sys_user.id (发起时显式指定, 流程设计器后置)
    action           SMALLINT CHECK (action IN (2, 3)),     -- null未处理/2同意/3拒绝 (对齐原站 op_type)
    comment          VARCHAR(500),                          -- 审批意见 (驳回必填在写侧闸)
    acted_at         TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_approval_step_seq ON hros_approval_step (form_id, seq)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_approval_step_approver ON hros_approval_step (approver_user_id);
COMMENT ON TABLE hros_approval_step IS '审批链节点 (顺序单签, 动作即终局于本节点; 软删)';
