-- =====================================================================
-- V122__hros_econtract_schema.sql — hros 复刻「台账留桩·电子合同登记簿」
--   定位 = 台账桩: 列表 + 登记 + 编辑 + 解除流转; 外部电子签署对接刻意不做。
--   * hros_con_contract  合同台账: 员工×合同编号 (未删行内唯一);
--     类型 1 劳动合同 / 2 保密协议 / 3 实习协议; 期限类型 1 固定期限 / 2 无固定期限
--     (固定期限必填到期日、无固定期限不落到期日, 代码闸 CON-1008/1009);
--     状态列 DB 只存 1 履行中 / 4 已解除 (解除终态, CHECK 双钉),
--     〔台账桩裁剪〕「即将到期/已到期」不设定时任务翻转 —— 读时按到期日现算标注
--     (见 EcontractMapping.displayStatus), 30 天窗常量在 EcontractConstants。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102/V108/V118);
--   跨表逻辑外键不加 DB FK 约束 (同考勤/薪酬口径)。
-- =====================================================================

CREATE TABLE hros_con_contract (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id   BIGINT      NOT NULL,                -- hros_employee (逻辑外键, 写侧 CON-1005)
    contract_no   VARCHAR(50) NOT NULL,                -- 合同编号 (未删行内唯一, 写侧 CON-1002)
    contract_type SMALLINT    NOT NULL CHECK (contract_type IN (1, 2, 3)), -- 1 劳动合同/2 保密协议/3 实习协议
    term_type     SMALLINT    NOT NULL CHECK (term_type IN (1, 2)),        -- 1 固定期限 / 2 无固定期限
    start_date    DATE        NOT NULL,
    end_date      DATE CHECK (end_date >= start_date), -- 固定期限必填 (CHECK 只钉先后, 必填在代码闸)
    status        SMALLINT    NOT NULL DEFAULT 1 CHECK (status IN (1, 4)), -- DB 只存 1 履行中 / 4 已解除
    remark        VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_con_contract_no ON hros_con_contract (contract_no) WHERE deleted = FALSE;
CREATE INDEX idx_hros_con_contract_employee ON hros_con_contract (employee_id);
COMMENT ON TABLE hros_con_contract IS '电子合同登记簿 (台账桩: 无外部签署; 到期态读时现算, DB 只存履行中/已解除)';
