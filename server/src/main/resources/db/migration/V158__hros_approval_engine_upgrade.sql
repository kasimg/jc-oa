-- =====================================================================
-- V158__hros_approval_engine_upgrade.sql — 审批乙档 (全量复刻刀9/10 之 9a)
--   * hros_approval_route 条件扩金额维 (amount_op/amount/amount2, 码值复用时长算子
--     1~6 语义: 大于/大于等于/等于/小于/小于等于/介于) + 两个链级配置:
--     dedup_mode 审批人去重 (1 全部保留/2 自动通过重复/3 自动跳过重复),
--     empty_node_mode 节点无人兜底 (1 拒绝发起/2 跳过空节点)。
--   * hros_approval_form +amount 金额列 (路由金额维与薪酬审批型共用载荷)。
--   * hros_emp_label_rel 员工×标签绑定表 (V129 预留: 字典有表绑定无表; 路由节点
--     source=tag 的选人消费源; 顺带回写 hros_employee_label.employee_number 现算口径)。
--   * 节点选人来源扩三态 (无列变更, nodes JSONB 形状扩展): dept_leader_chain 连续
--     多级负责人 (level 级数) / tag 指定标签 (labelIds) / applicant_self 申请人本人。
--   〔自研定案〕加签为「当前节点后插一级」(seq 后移, 上限 10 不变); 转交只换当前
--     未处理行的应处理人; 交接 = 在途未处理行 + 当前指针整体换人, 不改路由规则。
-- =====================================================================

ALTER TABLE hros_approval_route
    ADD COLUMN amount_op       SMALLINT CHECK (amount_op BETWEEN 1 AND 6),
    ADD COLUMN amount          NUMERIC(12,2),
    ADD COLUMN amount2         NUMERIC(12,2),
    ADD COLUMN dedup_mode      SMALLINT NOT NULL DEFAULT 1 CHECK (dedup_mode IN (1, 2, 3)),
    ADD COLUMN empty_node_mode SMALLINT NOT NULL DEFAULT 1 CHECK (empty_node_mode IN (1, 2));
COMMENT ON COLUMN hros_approval_route.dedup_mode IS '审批人去重: 1 全部保留/2 自动通过重复/3 自动跳过重复';
COMMENT ON COLUMN hros_approval_route.empty_node_mode IS '节点无人兜底: 1 拒绝发起/2 跳过空节点';

ALTER TABLE hros_approval_form
    ADD COLUMN amount NUMERIC(12,2);
COMMENT ON COLUMN hros_approval_form.amount IS '单据金额 (路由金额维条件与薪酬审批型共用; 可空 = 不参与金额匹配)';

CREATE TABLE hros_emp_label_rel (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    label_id    BIGINT NOT NULL,                 -- hros_employee_label
    employee_id BIGINT NOT NULL,                 -- hros_employee
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_emp_label_rel ON hros_emp_label_rel (label_id, employee_id)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_emp_label_rel_emp ON hros_emp_label_rel (employee_id);
COMMENT ON TABLE hros_emp_label_rel IS '员工×标签绑定 (V129 预留落地; 审批路由 tag 选人源 + 标签页计数现算源)';
