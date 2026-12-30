-- =====================================================================
-- V383__inquiry_quote__inquiry_quote.sql — 独立询报价记录表、权限与字段基线 (operating-accounts ticket 03)
--   * 新建 inquiry_quote: 立项前即可记录客户/潜在客户、业务时间、环节、数据类型、计价单位、队列、
--     报价单价/金额、结构化计价条件 JSONB [{name,value}]、原始计价备注与凭证附件元数据
--     [{id,name,size,type,path}] (本体 FileStore biz=inquiry, 上传读闸 act:inquiry.edit);
--     状态 0 跟进中 / 1 已成交(已关联项目) / 2 未成交; 成交后按项目编号关联 prj_project;
--     未成交保留可选原因, 不产生任何项目应收/供应商应付/经营金额;
--     version 每次有效修改或状态流转递增 (ADR 0008 历史计价台账钩子), 变更前后值入 biz_trail_record.
--   * 菜单权限树: menu:inquiry (主业务 grp:G1, path=inquiry) + page:inquiry + act:inquiry.edit;
--     admin 三行显式授; 内部角色 business/finance/pdirector/bdirector/gm/odirector 勾 menu+page,
--     business/pdirector/bdirector/gm/odirector 授 act:inquiry.edit (finance 只读); 载体同批追加.
--     与 server/db/seed/auth.sql 尾部 §33 同值 (V48 双写纪律), 重放幂等.
--   * fieldAcl 基线: inquiries.customerName/quotePrice/quoteAmount 登记默认 HIDE,
--     七个 money 基线 (business/bdirector/admin/finance/gm/pdirector/odirector) 录 VISIBLE;
--     employee/pm/supplier/hr 由 readAcl denyBases 整键拦除 (执行侧项目经理看不到客户报价).
-- =====================================================================

CREATE TABLE inquiry_quote (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id   BIGINT,                                  -- 客户档案 id (可空 = 潜在客户)
    customer_name VARCHAR(200)  NOT NULL DEFAULT '',       -- 客户名称快照 / 潜在客户名称
    biz_date      DATE          NOT NULL,                  -- 业务时间 (报价对应业务发生日)
    stage         VARCHAR(100)  NOT NULL DEFAULT '',       -- 环节
    data_type     VARCHAR(100)  NOT NULL DEFAULT '',       -- 数据类型
    unit          VARCHAR(50)   NOT NULL DEFAULT '',       -- 计价单位
    queue         VARCHAR(100)  NOT NULL DEFAULT '',       -- 队列
    quote_price   NUMERIC(20,8),                           -- 报价单价 (业务精度, 可空)
    quote_amount  NUMERIC(16,2),                           -- 报价金额 (到分, 可空)
    conditions    JSONB         NOT NULL DEFAULT '[]'::jsonb, -- 高频结构化计价条件 [{name,value}]
    raw_note      TEXT          NOT NULL DEFAULT '',       -- 原始计价备注 (特殊要求原文)
    attachments   JSONB         NOT NULL DEFAULT '[]'::jsonb, -- 凭证附件 [{id,name,size,type,path}]
    lost_reason   VARCHAR(500)  NOT NULL DEFAULT '',       -- 未成交原因 (可选)
    status        SMALLINT      NOT NULL DEFAULT 0 CHECK (status IN (0, 1, 2)),
                                                           -- 0 跟进中 / 1 已成交(已关联项目) / 2 未成交
    project_id    BIGINT,                                  -- 关联项目 prj_project.id (成交立项后写)
    source        VARCHAR(64)   NOT NULL DEFAULT '询报价记录', -- 价格来源留档 (ADR 0008)
    version       INTEGER       NOT NULL DEFAULT 1,        -- 记录版本 (修改/状态流转递增)
    created_by    BIGINT,
    created_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by    BIGINT,
    updated_at    TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted       BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_inquiry_quote_status ON inquiry_quote (status) WHERE deleted = FALSE;
CREATE INDEX idx_inquiry_quote_project ON inquiry_quote (project_id) WHERE deleted = FALSE;
CREATE INDEX idx_inquiry_quote_biz_date ON inquiry_quote (biz_date DESC, id DESC) WHERE deleted = FALSE;
COMMENT ON TABLE inquiry_quote IS '独立询报价记录 (立项前可建, 成交后按项目编号关联项目; 不产生经营金额)';
COMMENT ON COLUMN inquiry_quote.status IS '0 跟进中 / 1 已成交(已关联项目) / 2 未成交';
COMMENT ON COLUMN inquiry_quote.conditions IS '高频结构化计价条件 JSONB [{name,value}]';
COMMENT ON COLUMN inquiry_quote.attachments IS '凭证附件元数据 JSONB [{id,name,size,type,path}] (FileStore biz=inquiry)';
COMMENT ON COLUMN inquiry_quote.version IS '记录版本 (有效修改/状态流转递增, 供留痕与历史计价台账引用)';

-- ---------- 菜单权限树 (免 id, 挂主业务 grp:G1; 照 V274/V364 形) ----------
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT g.id, '询报价记录', 1, 'inquiry', 'inquiry/index', 'menu:inquiry', 'file-text', 35, 0, 0
  FROM sys_menu g
 WHERE g.perms = 'grp:G1'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'menu:inquiry');

INSERT INTO sys_menu (parent_id, name, menu_type, path, component, perms, icon, order_num, visible, status)
SELECT m.id, '询报价记录页（立项前询报价与项目追溯）', 1, NULL, NULL, 'page:inquiry', NULL, 0, 1, 0
  FROM sys_menu m
 WHERE m.perms = 'menu:inquiry'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'page:inquiry');

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num, visible, status)
SELECT p.id, '新建/编辑/标记未成交/关联项目', 2, 'act:inquiry.edit', 10, 1, 0
  FROM sys_menu p
 WHERE p.perms = 'page:inquiry'
   AND NOT EXISTS (SELECT 1 FROM sys_menu WHERE perms = 'act:inquiry.edit');

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'admin' AND r.deleted = FALSE
   AND m.perms IN ('menu:inquiry', 'page:inquiry', 'act:inquiry.edit')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms IN ('menu:inquiry', 'page:inquiry')
 ON CONFLICT (role_id, menu_id) DO NOTHING;

INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key IN ('business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND r.deleted = FALSE
   AND m.perms = 'act:inquiry.edit'
 ON CONFLICT (role_id, menu_id) DO NOTHING;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["menu:inquiry", "page:inquiry"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'finance', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["menu:inquiry"]'::jsonb;

UPDATE sys_field_data f
   SET data = jsonb_set(f.data, '{points}',
                        (f.data->'points') || '["act:inquiry.edit"]'::jsonb, TRUE)
  FROM sys_role r
 WHERE f.biz_object = 'sysadmin.role'
   AND f.biz_id = r.id
   AND r.deleted = FALSE
   AND r.role_key IN ('admin', 'business', 'pdirector', 'bdirector', 'gm', 'odirector')
   AND jsonb_typeof(f.data->'points') = 'array'
   AND NOT f.data->'points' @> '["act:inquiry.edit"]'::jsonb;

UPDATE sys_field_data
   SET data = jsonb_set(data, '{fields}', (data->'fields') || '{
     "inquiries.customerName":"VISIBLE",
     "inquiries.quotePrice":"VISIBLE",
     "inquiries.quoteAmount":"VISIBLE"}'::jsonb, TRUE)
 WHERE biz_object IN (
   'sysadmin.field_acl_base.business', 'sysadmin.field_acl_base.bdirector',
   'sysadmin.field_acl_base.admin', 'sysadmin.field_acl_base.finance',
   'sysadmin.field_acl_base.gm', 'sysadmin.field_acl_base.pdirector',
   'sysadmin.field_acl_base.odirector');
