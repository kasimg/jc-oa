-- V17: 财务·总账与杂项 (t2.4, 对齐 app finance-misc.js 票据管理/财务看板; 口径基线 db/04 + 附录5/6)
--   fin_cust_map      客户名称映射 (附录6.2: 发票 PDF 购方全称 → 客户主档)
--   fin_cust_map_log  映射变更留痕 (append-only)
--   fin_invoice_log   发票留痕 (BR-AR-2, 接管 t2.3 差异#4; 开票写 CREATE 痕)
--   划界: 银行流水/成本管理页与看板成本结构/现金信息随 t2.6 (db/05 域); PDF 发票解析/
--   供应商发票投影随附件域; 红冲无 app 入口不造 API (留痕设施已备)。见 docs/specs/finance-misc.md

CREATE TABLE fin_cust_map (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    pdf_name      VARCHAR(255)  NOT NULL, -- 发票 PDF 购方工商全称
    customer_id   BIGINT        NOT NULL,
    customer_name VARCHAR(200)  NOT NULL, -- 快照 (简称优先, 汇总名)
    remark        VARCHAR(500),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_fin_cust_map_pdf UNIQUE (pdf_name)
);
COMMENT ON TABLE fin_cust_map IS '客户名称映射 (附录6.2; PDF 解析对齐汇总名, 先手工维护, 附件域后接启发式预填)';

CREATE TABLE fin_cust_map_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    map_id        BIGINT        NOT NULL,
    action        VARCHAR(20)   NOT NULL, -- CREATE/UPDATE
    detail        VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_fin_cust_map_log ON fin_cust_map_log (map_id, id DESC);
COMMENT ON TABLE fin_cust_map_log IS '映射变更留痕 (append-only; app「映射变更留痕」)';

CREATE TABLE fin_invoice_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    invoice_id    BIGINT        NOT NULL,
    action        VARCHAR(20)   NOT NULL, -- CREATE/REVERSAL/ADJUST
    detail        VARCHAR(500),
    operator_name VARCHAR(100)  NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_fin_invoice_log ON fin_invoice_log (invoice_id, id DESC);
COMMENT ON TABLE fin_invoice_log IS '发票留痕 (db/04 BR-AR-2: 录入/红冲/分类变更; REVERSAL/ADJUST 入口随总账域)';

-- ---------------------------------------------------------------------
-- 菜单/权限点: 票据管理 (商务/财务/总监可见, 映射维护=商务/管理员) + 财务看板 (canSeeMoney 域)
-- ---------------------------------------------------------------------
INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (245, 0,   '票据管理',    1, '/finance/invoice', 'finance/invoice', 'finance:invoiceCenter', 41, 0, 0),
    (246, 245, '客户名称映射', 2, NULL, NULL, 'finance:custMap', 10, 0, 0),
    (247, 0,   '财务看板',    1, '/finance/board',   'finance/board',   'finance:board',        42, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 245), (1, 246), (1, 247),
    (2, 245), (2, 246), (2, 247),
    (5, 245),           (5, 247),
    (7, 245),           (7, 247),
    (8, 247);
