-- V25: 项目日报 + 非研发时间审批 (t2.10, BR-DR-1~5 + BR-RD-5)
CREATE TABLE daily_report (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    project_id   BIGINT        NOT NULL,
    supplier_id  BIGINT        NOT NULL,
    report_date  DATE          NOT NULL,
    qty          JSONB         NOT NULL DEFAULT '[]',
    people       JSONB         NOT NULL DEFAULT '[]',
    by_name      VARCHAR(100)  NOT NULL,
    edit_by_name VARCHAR(100),
    edit_at      TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_daily_report UNIQUE (project_id, supplier_id, report_date)
);
CREATE INDEX idx_daily_report_proj ON daily_report (project_id, report_date);

CREATE TABLE daily_report_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    report_id     BIGINT        NOT NULL,
    action        VARCHAR(20)   NOT NULL,
    detail        VARCHAR(1000),
    operator_name VARCHAR(100)  NOT NULL,
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now()
);
CREATE INDEX idx_daily_report_log ON daily_report_log (report_id, id DESC);

CREATE TABLE rd_non_dev (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    code         VARCHAR(32)   NOT NULL,
    project_id   BIGINT        NOT NULL,
    month        CHAR(7)       NOT NULL,
    members      JSONB         NOT NULL DEFAULT '[]',
    start_at     TIMESTAMPTZ   NOT NULL,
    end_at       TIMESTAMPTZ   NOT NULL,
    minutes      INT           NOT NULL DEFAULT 0,
    reason       VARCHAR(500),
    state        SMALLINT      NOT NULL DEFAULT 0,
    reject_note  VARCHAR(500),
    by_name      VARCHAR(100),
    created_by BIGINT,
    created_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ   NOT NULL DEFAULT now(),
    deleted    BOOLEAN       NOT NULL DEFAULT FALSE,
    CONSTRAINT uk_rd_non_dev_code UNIQUE (code)
);

CREATE TABLE rd_workday (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    month      CHAR(7)       NOT NULL,
    days       INT           NOT NULL,
    CONSTRAINT uk_rd_workday_month UNIQUE (month)
);

INSERT INTO sys_menu (id, parent_id, name, menu_type, path, component, perms, order_num, visible, status)
OVERRIDING SYSTEM VALUE VALUES
    (300, 0, '日报填报',   2, NULL, NULL, 'project:daily',     60, 0, 0),
    (301, 0, '非研发时间', 2, NULL, NULL, 'project:rdNonDev',  61, 0, 0),
    (302, 0, '非研发审批', 2, NULL, NULL, 'project:rdNonDevApprove', 62, 0, 0);

INSERT INTO sys_role_menu (role_id, menu_id) VALUES
    (1, 300), (1, 301), (1, 302),
    (2, 300), (3, 300), (5, 300),
    (6, 301), (6, 302),
    (7, 300), (9, 300);
