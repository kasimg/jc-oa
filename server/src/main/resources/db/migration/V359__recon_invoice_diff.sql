-- =====================================================================
-- V359__recon_invoice_diff.sql — 逐票结算开票差异核对与对账确认 (reconcile ticket 07)
--   * recon_invoice_diff: 每张销项发票一行当前核对状态:
--       结算开票差额 = 关联客户结算含税金额合计 − 发票价税合计
--       (正数结算较高 / 负数开票较高; 已入账到分零容差; 未关联结算差额为空);
--       check_state 核对状态 (待关联结算/一致/待确认/已确认) 与
--       progress_state 异常处理进度 (待办/待处理/处理中/已确认/已解决/空=无异常) 分开记录;
--       basis_key/basis_version 留核对依据签名与版本, 确认时校验过期;
--       invoice_version/linked_amount/diff_amount/confirmed_* 保存当前状态 (确认快照另落
--       biz_trail_record CONFIRM_SNAPSHOT, 历史只追加不覆盖);
--   * recon_invoice_diff_event: 处理历史 (append-only; 创建/重核/说明/确认), 只插入不更新删除;
--       说明文本、状态前后值、依据版本与差额快照供异常中心与时间线追溯。
-- =====================================================================

CREATE TABLE recon_invoice_diff (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id            BIGINT        NOT NULL,
    invoice_no            VARCHAR(64)   NOT NULL DEFAULT '',
    invoice_version       INTEGER       NOT NULL DEFAULT 1,
    invoice_amount        NUMERIC(16,2) NOT NULL DEFAULT 0,
    project_id            BIGINT,
    project_code          VARCHAR(64)   NOT NULL DEFAULT '',
    project_name          VARCHAR(256)  NOT NULL DEFAULT '',
    customer_id           BIGINT,
    customer_name         VARCHAR(256)  NOT NULL DEFAULT '',
    linked_settle_ids     JSONB         NOT NULL DEFAULT '[]'::jsonb,
    linked_amount         NUMERIC(16,2) NOT NULL DEFAULT 0,
    diff_amount           NUMERIC(16,2),
    diff_side             VARCHAR(16)   NOT NULL DEFAULT '',
    check_state           VARCHAR(16)   NOT NULL DEFAULT '待关联结算',
    progress_state        VARCHAR(16)   NOT NULL DEFAULT '',
    basis_version         INTEGER       NOT NULL DEFAULT 1,
    basis_key             VARCHAR(512)  NOT NULL DEFAULT '',
    explanation           TEXT          NOT NULL DEFAULT '',
    explained_by          VARCHAR(128)  NOT NULL DEFAULT '',
    explained_at          TIMESTAMPTZ,
    confirmed_trail_id    BIGINT,
    confirmed_by          VARCHAR(128)  NOT NULL DEFAULT '',
    confirmed_at          TIMESTAMPTZ,
    confirmed_reason      TEXT          NOT NULL DEFAULT '',
    confirmed_conclusion  VARCHAR(256)  NOT NULL DEFAULT '',
    confirmed_diff        NUMERIC(16,2),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN     NOT NULL DEFAULT FALSE,
    CONSTRAINT ck_recon_diff_check_state CHECK (check_state IN
        ('待关联结算', '一致', '待确认', '已确认')),
    CONSTRAINT ck_recon_diff_progress_state CHECK (progress_state IN
        ('', '待办', '待处理', '处理中', '已确认', '已解决')),
    CONSTRAINT ck_recon_diff_side CHECK (diff_side IN
        ('', '结算较高', '开票较高', '一致')),
    CONSTRAINT ck_recon_diff_linked_amount CHECK (linked_amount >= 0),
    CONSTRAINT ck_recon_diff_basis_version CHECK (basis_version >= 1)
);
CREATE UNIQUE INDEX uk_recon_invoice_diff_invoice ON recon_invoice_diff (invoice_id)
    WHERE deleted = FALSE;
CREATE INDEX idx_recon_invoice_diff_project ON recon_invoice_diff (project_code);
CREATE INDEX idx_recon_invoice_diff_states ON recon_invoice_diff (check_state, progress_state);
COMMENT ON TABLE recon_invoice_diff IS '逐票结算开票差异核对当前状态 (一票一行; 确认快照存 biz_trail_record CONFIRM_SNAPSHOT 不可覆盖)';
COMMENT ON COLUMN recon_invoice_diff.invoice_id IS '销项发票 (fin_invoice.id, direction=1)';
COMMENT ON COLUMN recon_invoice_diff.invoice_version IS '核对时发票单据版本快照';
COMMENT ON COLUMN recon_invoice_diff.linked_settle_ids IS '关联客户结算期 id 数组 JSONB';
COMMENT ON COLUMN recon_invoice_diff.linked_amount IS '关联客户结算含税金额合计 (取结算期当前金额, 入账到分)';
COMMENT ON COLUMN recon_invoice_diff.diff_amount IS '结算开票差额 = 关联结算含税合计 − 发票价税合计; 未关联结算为空, 正数结算较高/负数开票较高';
COMMENT ON COLUMN recon_invoice_diff.diff_side IS '差额方向展示词: 结算较高/开票较高/一致; 未关联空';
COMMENT ON COLUMN recon_invoice_diff.check_state IS '核对状态: 待关联结算/一致/待确认/已确认';
COMMENT ON COLUMN recon_invoice_diff.progress_state IS '异常处理进度: 待办/待处理/处理中/已确认/已解决; 初次相符空=不创建差异事项';
COMMENT ON COLUMN recon_invoice_diff.basis_version IS '核对依据版本 (单据版本/关联关系/金额变化即递增, 确认须带最新版本)';
COMMENT ON COLUMN recon_invoice_diff.basis_key IS '核对依据签名 (发票 id+版本+金额 | 关联结算 id+版本+金额 有序串)';
COMMENT ON COLUMN recon_invoice_diff.explanation IS '当前有效差异说明 (依据变化后清空, 历史在事件与时间线)';
COMMENT ON COLUMN recon_invoice_diff.confirmed_trail_id IS '当前有效确认快照 (biz_trail_record.id)';
COMMENT ON COLUMN recon_invoice_diff.confirmed_diff IS '当前有效确认时的差额快照';

CREATE TABLE recon_invoice_diff_event (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    diff_id             BIGINT        NOT NULL,
    invoice_id          BIGINT        NOT NULL,
    event_type          VARCHAR(16)   NOT NULL,
    from_check_state    VARCHAR(16)   NOT NULL DEFAULT '',
    to_check_state      VARCHAR(16)   NOT NULL DEFAULT '',
    from_progress_state VARCHAR(16)   NOT NULL DEFAULT '',
    to_progress_state   VARCHAR(16)   NOT NULL DEFAULT '',
    diff_amount         NUMERIC(16,2),
    linked_amount       NUMERIC(16,2) NOT NULL DEFAULT 0,
    invoice_amount      NUMERIC(16,2) NOT NULL DEFAULT 0,
    basis_version       INTEGER       NOT NULL DEFAULT 1,
    note                TEXT          NOT NULL DEFAULT '',
    actor_name          VARCHAR(128)  NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    CONSTRAINT ck_recon_diff_event_type CHECK (event_type IN ('CREATED', 'RECHECK', 'EXPLAIN', 'CONFIRM')),
    CONSTRAINT ck_recon_diff_event_basis_version CHECK (basis_version >= 1)
);
CREATE INDEX idx_recon_diff_event_invoice ON recon_invoice_diff_event (invoice_id, id);
CREATE INDEX idx_recon_diff_event_diff ON recon_invoice_diff_event (diff_id, id);
COMMENT ON TABLE recon_invoice_diff_event IS '结算开票差异处理历史 (append-only; 创建/重新核对/补充说明/财务确认, 说明与确认记录保留)';
COMMENT ON COLUMN recon_invoice_diff_event.event_type IS 'CREATED 创建 / RECHECK 重新核对 / EXPLAIN 补充说明 / CONFIRM 财务确认';
COMMENT ON COLUMN recon_invoice_diff_event.note IS '说明文本或确认原因';
