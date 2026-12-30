-- =====================================================================
-- V469__base_operating_expense.sql — 基地支出分类字典、固定审批申请表、单基地支出主表与留痕 (ticket 10)
--   * base_expense_category: 基地支出分类字典（预设 8 项，不含自营工资；已引用只停用不物理删除）
--   * sys_dict_type / sys_dict_data: 镜像字典 'base_expense_category' 供审批引擎 dictPick 控件消费
--   * hros_approval_custom_type / hros_approval_flow_def: 预设固定审批表单 2140「基地支出申请表」
--   * base_operating_expense: 单基地支出主表（need_payment=TRUE 审批入账冻结 + 预留 Ticket 11 AP/跟进/作废列；
--     need_payment=FALSE 仅备案直录，与需付款口径严格分列）
--   * base_expense_log: append-only 留痕表（仅备案修改/软作废及审批入账追踪）
-- =====================================================================

-- ---------- 1. 基地支出分类字典 ----------
CREATE TABLE IF NOT EXISTS base_expense_category (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by BIGINT,
    created_at TIMESTAMP,
    updated_by BIGINT,
    updated_at TIMESTAMP,
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    name       VARCHAR(60) NOT NULL,
    sort_num   INT         NOT NULL DEFAULT 0,
    enabled    BOOLEAN     NOT NULL DEFAULT TRUE,
    preset     BOOLEAN     NOT NULL DEFAULT FALSE
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_expense_category_name
    ON base_expense_category (name) WHERE deleted = FALSE;

COMMENT ON TABLE base_expense_category IS
    '基地支出分类字典（预设 8 项不含自营工资；已引用分类仅可停用不可物理删除）';

INSERT INTO base_expense_category (name, sort_num, enabled, preset)
SELECT v.name, v.sort_num, TRUE, TRUE
  FROM (VALUES
      ('社保费用', 10),
      ('人力服务费', 20),
      ('办公消耗品', 30),
      ('水电费', 40),
      ('房租', 50),
      ('其他', 60),
      ('税费', 70),
      ('技术服务费', 80)
  ) AS v(name, sort_num)
 WHERE NOT EXISTS (
     SELECT 1 FROM base_expense_category c
      WHERE c.name = v.name AND c.deleted = FALSE
 );

-- ---------- 2. 审批控件 dictPick 绑定字典（只读镜像，维护唯一入口为基地支出分类字典） ----------
INSERT INTO sys_dict_type (dict_name, dict_type, status, remark)
SELECT '基地支出分类', 'base_expense_category', 0,
       '基地支出分类字典镜像（由 base_expense_category 同步，不含自营工资）'
 WHERE NOT EXISTS (
     SELECT 1 FROM sys_dict_type WHERE dict_type = 'base_expense_category' AND deleted = FALSE
 );

INSERT INTO sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
SELECT 'base_expense_category', v.name, v.name, v.sort_num, 0
  FROM (VALUES
      ('社保费用', 10),
      ('人力服务费', 20),
      ('办公消耗品', 30),
      ('水电费', 40),
      ('房租', 50),
      ('其他', 60),
      ('税费', 70),
      ('技术服务费', 80)
  ) AS v(name, sort_num)
 WHERE NOT EXISTS (
     SELECT 1 FROM sys_dict_data d
      WHERE d.dict_type = 'base_expense_category'
        AND d.dict_label = v.name
        AND d.deleted = FALSE
 );

-- ---------- 3. 预设固定审批表单 2140「基地支出申请表」与默认审批链 ----------
INSERT INTO hros_approval_custom_type
  (form_type, name, remark, enabled, component, preset, ext, apply_hidden, retired)
SELECT 2140, '基地支出申请表',
       '需财务付款的基地支出统一申请表：提交固化全部快照，终审通过幂等入账并整单冻结',
       TRUE, NULL, TRUE,
       '{"controls":["base","dictPick","amount","date","text","textarea","text#2","text#3","text#4","text#5","date#2","attach"],
         "meta":{
           "base":{"name":"所属基地","required":true},
           "dictPick":{"name":"支出分类","required":true,"dictType":"base_expense_category"},
           "amount":{"name":"费用金额","required":true},
           "date":{"name":"发生日期","required":true},
           "text":{"name":"费用归属月","required":false,"hint":"yyyy-MM（留空默认取发生日期所在月份）"},
           "textarea":{"name":"事由","required":true},
           "text#2":{"name":"付款主体","required":true},
           "text#3":{"name":"收款方","required":true},
           "text#4":{"name":"收款银行","required":true},
           "text#5":{"name":"收款账号","required":true},
           "date#2":{"name":"期望付款日","required":false},
           "attach":{"name":"附件","required":false}}}'::jsonb,
       FALSE, FALSE
 WHERE NOT EXISTS (
     SELECT 1 FROM hros_approval_custom_type WHERE form_type = 2140 AND deleted = FALSE
 );

INSERT INTO hros_approval_flow_def
  (form_type, name, tree, dedup_mode, empty_node_mode, enabled)
SELECT 2140, '基地支出默认审批',
       jsonb_build_array(
         jsonb_build_object(
           'kind', 'approver', 'mode', 'sequence', 'source', 'applicant_choice', 'userIds', '[]'::jsonb
         )
       ),
       1, 1, TRUE
 WHERE NOT EXISTS (
     SELECT 1 FROM hros_approval_flow_def WHERE form_type = 2140 AND deleted = FALSE
 );

-- ---------- 4. 单基地支出主表（需付款审批 + 仅备案直录 + Ticket 11 AP/跟进/软作废预留列） ----------
CREATE TABLE IF NOT EXISTS base_operating_expense (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by        BIGINT,
    created_at        TIMESTAMP,
    updated_by        BIGINT,
    updated_at        TIMESTAMP,
    deleted           BOOLEAN        NOT NULL DEFAULT FALSE,
    code              VARCHAR(32)    NOT NULL,
    base_id           BIGINT         NOT NULL,
    base_name         VARCHAR(120)   NOT NULL,
    category_id       BIGINT,
    category_name     VARCHAR(60)    NOT NULL,
    need_payment      BOOLEAN        NOT NULL,
    amount            NUMERIC(18, 2) NOT NULL CHECK (amount > 0),
    occurred_on       DATE           NOT NULL,
    attribution_month VARCHAR(7)     NOT NULL,
    reason            TEXT           NOT NULL DEFAULT '',
    attachments       JSONB          NOT NULL DEFAULT '[]'::jsonb,
    approval_form_id  BIGINT,
    payer_entity      VARCHAR(120)   NOT NULL DEFAULT '',
    payee_name        VARCHAR(120)   NOT NULL DEFAULT '',
    payee_bank        VARCHAR(120)   NOT NULL DEFAULT '',
    payee_account     VARCHAR(120)   NOT NULL DEFAULT '',
    expected_pay_date DATE,
    applicant_user_id BIGINT,
    applicant_name    VARCHAR(80)    NOT NULL DEFAULT '',
    approved_at       TIMESTAMP,
    copied_from_id    BIGINT,
    operator_user_id  BIGINT,
    operator_name     VARCHAR(80)    NOT NULL DEFAULT '',
    recorded_at       TIMESTAMP,
    follow_up_stopped BOOLEAN        NOT NULL DEFAULT FALSE,
    follow_up_note    VARCHAR(255)   NOT NULL DEFAULT '',
    follow_up_by      BIGINT,
    follow_up_at      TIMESTAMP,
    voided            BOOLEAN        NOT NULL DEFAULT FALSE,
    void_reason       VARCHAR(255)   NOT NULL DEFAULT '',
    voided_by         BIGINT,
    voided_by_name    VARCHAR(80)    NOT NULL DEFAULT '',
    voided_at         TIMESTAMP
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_base_op_expense_code
    ON base_operating_expense (code) WHERE deleted = FALSE;
CREATE UNIQUE INDEX IF NOT EXISTS uk_base_op_expense_approval_form
    ON base_operating_expense (approval_form_id)
    WHERE approval_form_id IS NOT NULL AND deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_op_expense_base_month
    ON base_operating_expense (base_id, attribution_month) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_op_expense_category
    ON base_operating_expense (category_id) WHERE deleted = FALSE;
CREATE INDEX IF NOT EXISTS idx_base_op_expense_need_pay
    ON base_operating_expense (need_payment, voided) WHERE deleted = FALSE;

COMMENT ON TABLE base_operating_expense IS
    '单基地支出主表（need_payment=TRUE 审批终审入账冻结；need_payment=FALSE 仅备案直录单列；含 Ticket 11 AP/跟进/作废字段）';

-- ---------- 5. 基地支出操作留痕表（append-only） ----------
CREATE TABLE IF NOT EXISTS base_expense_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    created_by    BIGINT,
    created_at    TIMESTAMP,
    expense_id    BIGINT      NOT NULL,
    action        VARCHAR(32) NOT NULL,
    operator_id   BIGINT,
    operator_name VARCHAR(80) NOT NULL DEFAULT '',
    reason        TEXT        NOT NULL DEFAULT '',
    before_json   JSONB,
    after_json    JSONB
);

CREATE INDEX IF NOT EXISTS idx_base_expense_log_expense
    ON base_expense_log (expense_id, id);

COMMENT ON TABLE base_expense_log IS
    '基地支出操作留痕表（append-only：仅备案修改/软作废、审批入账与后续财务作废留痕）';
