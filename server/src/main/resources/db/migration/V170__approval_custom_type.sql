-- =====================================================================
-- V170__approval_custom_type.sql — 审批中心自定义审批类型 (grilling 2026-10-28 拍板):
--   * hros_approval_custom_type: 用户自建审批类型 (form_type 2000+ 服务端发号,
--     内置 1~103 不动)。停用 = 不可再发起 (存量单与流程定义不受影响);
--     删除守卫 = 该型已有审批单时后端拒删 (APR-1096), 引导走停用。
--   * hros_approval_form.form_type CHECK 扩: 自定义码段 form_type >= 2000 放行
--     (具体某个 2000+ 码必须在 custom_type 表存在且启用才可发起, 闸在 ApprovalFactory)。
--   * hros_approval_form 加 attachments JSONB: 全类型通用附件 (发起/重提收
--     [{id,name,size,type,at,by,path}]), 文件本体走 FileStore biz=approval
--     (FileConstants.BIZ 同批扩), 单据只存元数据快照 —— 与 settle invFiles 同载体法。
--   * 金额条件维: 自定义型通用表单 = 事由必填 + 金额选填 + 附件; amount 列 V158 已有
--     (条件「金额」维匹配零迁移), 维度元数据 ApprovalConditionDimEnum 同批扩 2000+ 段。
-- =====================================================================

CREATE TABLE hros_approval_custom_type (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    form_type  INT           NOT NULL,   -- 对外即 hros_approval_form.form_type (2000+, 服务端发号)
    name       VARCHAR(100)  NOT NULL,   -- 类型名 (发起下拉/列表类型列; formTypeText 动态源)
    remark     VARCHAR(500)  NOT NULL DEFAULT '',
    enabled    BOOLEAN       NOT NULL DEFAULT TRUE,   -- 停用 = 不可再发起
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_approval_custom_type_type
    ON hros_approval_custom_type (form_type) WHERE deleted = FALSE;

COMMENT ON TABLE hros_approval_custom_type IS '审批自定义类型 (form_type 2000+ 服务端发号, 软删)';
COMMENT ON COLUMN hros_approval_custom_type.enabled IS '停用 = 不可再发起; 存量单与流程定义不受影响';

ALTER TABLE hros_approval_form DROP CONSTRAINT hros_approval_form_form_type_check;
ALTER TABLE hros_approval_form
    ADD CONSTRAINT hros_approval_form_form_type_check
        CHECK (form_type IN (1, 2, 3, 4, 9, 10, 11, 12, 13, 30, 32,
                             40, 41, 42, 43, 44, 100, 101, 103)
               OR form_type >= 2000);

ALTER TABLE hros_approval_form
    ADD COLUMN attachments JSONB NOT NULL DEFAULT '[]'::jsonb;
COMMENT ON COLUMN hros_approval_form.attachments IS
    '附件元数据快照 [{id,name,size,type,at,by,path}] (文件本体 FileStore biz=approval)';
