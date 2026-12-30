-- =====================================================================
-- V123__hros_social_schema.sql — hros 复刻「台账留桩·社保公积金登记簿」
--   定位 = 台账桩: 列表 + 登记 + 编辑 + 停缴流转; 社保局/公积金中心缴费对接刻意不做。
--   * hros_soc_record  缴纳记录: 员工×年月×险种 未删行内唯一 (partial unique 兜底,
--     代码闸 SOC-1002); 险种 1 社保 / 2 公积金; 基数/公司/个人金额 NUMERIC(12,2)
--     (BigDecimal 口径, 红线 5; 负数入口拒 SOC-1005 + DB CHECK 双钉);
--     状态 1 正常 / 2 欠缴 / 3 已停缴 —— 停缴终态拒改值 (SOC-1007, 代码闸;
--     DB CHECK 不设流转白名单, 同薪酬单据宽栏风格)。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V118);
--   跨表逻辑外键不加 DB FK 约束。
-- =====================================================================

CREATE TABLE hros_soc_record (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT        NOT NULL,             -- hros_employee (逻辑外键, 写侧 SOC-1006)
    stat_year       SMALLINT      NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month      SMALLINT      NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    fund_kind       SMALLINT      NOT NULL CHECK (fund_kind IN (1, 2)), -- 1 社保 / 2 公积金
    base_amount     NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (base_amount >= 0),
    company_amount  NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (company_amount >= 0),
    personal_amount NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (personal_amount >= 0),
    status          SMALLINT      NOT NULL DEFAULT 1 CHECK (status IN (1, 2, 3)), -- 1 正常/2 欠缴/3 已停缴
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_soc_record_emp_period
    ON hros_soc_record (employee_id, stat_year, stat_month, fund_kind) WHERE deleted = FALSE;
CREATE INDEX idx_hros_soc_record_employee ON hros_soc_record (employee_id);
COMMENT ON TABLE hros_soc_record IS '社保公积金缴纳记录 (台账桩: 无缴费/申报对接; 员工×年月×险种唯一, 停缴终态)';
