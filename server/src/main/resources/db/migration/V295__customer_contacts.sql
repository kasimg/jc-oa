-- =====================================================================
-- V295__customer_contacts.sql — 客户对接人与项目选择刀 (方案 v1, D1/D2/D4/D5)
--   * 客户对接人明细表 1:N (仅姓名; 0 条合法, 不设主对接人)
--   * 部分唯一索引: 同客户同名在册最多一条, 软删后同名可重加
--   * prj_project.customer_contacts: 项目存对接人 id 字符串数组 (本刀只建列, 项目实体由切片 2 接)
--   * 存量 contact_name 有值客户回填为第一位; 旧两列 contact_name/contact_phone
--     原样保留、不再读写 (D5)
-- =====================================================================

CREATE TABLE cus_customer_contact (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    customer_id BIGINT        NOT NULL,
    name       VARCHAR(100)  NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_cus_customer_contact ON cus_customer_contact (customer_id);
CREATE UNIQUE INDEX uk_cus_customer_contact_name ON cus_customer_contact (customer_id, name)
    WHERE deleted = FALSE;
COMMENT ON TABLE cus_customer_contact IS '客户对接人明细 (仅姓名 1:N; 增量维护禁整表换号, 项目按 id 引用)';

ALTER TABLE prj_project ADD COLUMN customer_contacts JSONB NOT NULL DEFAULT '[]'::jsonb;
COMMENT ON COLUMN prj_project.customer_contacts IS '客户对接人 id 字符串数组 (读侧现查姓名并过滤悬空)';

-- 存量回填: 原单值 contact_name 迁成第一位 (trim 后非空的未删客户)
INSERT INTO cus_customer_contact (customer_id, name)
SELECT id, btrim(contact_name) FROM cus_customer
 WHERE deleted = FALSE AND contact_name IS NOT NULL AND btrim(contact_name) <> '';