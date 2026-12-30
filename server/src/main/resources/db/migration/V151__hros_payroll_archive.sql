-- =====================================================================
-- V151__hros_payroll_archive.sql — 薪酬「薪资档案与调薪」刀 (全量复刻刀2/10)
--   * hros_sal_archive     员工薪资档案版本行: 员工×生效日一版 (uk 兜底), 定薪/调薪都
--                          落新版本 (版本化, 刀5 月度单生成取「计薪期间内生效的最新版本」)。
--                          item_values JSONB = [{itemId, amount}] 固定月额明细;
--                          template_id = 定薪时点所属薪资组模板快照 (可空 = 未挂组);
--                          source 1 定薪 / 2 调薪; reason/remark 随单留痕。
--                          〔自研定案〕原站调薪任务态机 (salary_task_list) 不做 —— 写侧 0 payload
--                          无状态机证据 (payroll.md §5 缺口3), 本仓调薪即时落版本, 删除走逻辑删。
--   * hros_sal_settlement  离职结算单: 员工唯一 (uk), 薪资结算日 (校验不早于入职日, 原站
--                          personnel.md L78 实证口径) + 离职日期 (登记手填〔自研定案〕—— 原站
--                          取自离职单, 联动回写在刀10 人事侧接) + 应结总额 (人工核定) + 备注。
--   * hros_sal_stop        停薪名单: 员工唯一 (uk), 停薪日 + 原因 + stopped 旗 (恢复 = 翻旗
--                          留痕不删行); 刀5 生成计薪单时排除 stopped=TRUE 员工。
--   口径: 审计列/逻辑删照 V150; 三表均软删; 打印单据 (核定单/调整确认单/停薪确认单) 是
--   前端打印视图, 无后端表 (消费企业设置三开关, V150)。
-- =====================================================================

CREATE TABLE hros_sal_archive (
    id           BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id  BIGINT      NOT NULL,             -- hros_employee (在册在职口径写侧闸)
    enable_date  DATE        NOT NULL,             -- 生效日 (员工×生效日唯一, SAL-1061)
    template_id  BIGINT,                           -- 定薪时点组模板快照 (可空 = 未挂组)
    item_values  JSONB       NOT NULL DEFAULT '[]'::jsonb, -- [{itemId, amount}] 固定月额
    source       SMALLINT    NOT NULL CHECK (source IN (1, 2)), -- 1 定薪 / 2 调薪
    reason       VARCHAR(100) NOT NULL DEFAULT '',
    remark       VARCHAR(200) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_sal_archive_emp ON hros_sal_archive (employee_id, enable_date DESC);
COMMENT ON TABLE hros_sal_archive IS '员工薪资档案版本 (员工×生效日一版; 刀5 算薪取版本单源)';

CREATE TABLE hros_sal_settlement (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id     BIGINT      NOT NULL,          -- hros_employee (员工唯一 uk)
    settlement_date DATE        NOT NULL,          -- 薪资结算日 (≥入职日 SAL-1065)
    leave_date      DATE,                          -- 离职日期 (登记手填; 刀10 离职单联动回写)
    total_amount    NUMERIC(12,2) NOT NULL DEFAULT 0, -- 应结总额 (人工核定)
    remark          VARCHAR(200) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_settlement_emp ON hros_sal_settlement (employee_id) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_settlement IS '离职结算单 (员工唯一; 展示入职/转正/离职日期列拼自员工投影)';

CREATE TABLE hros_sal_stop (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT     NOT NULL,               -- hros_employee (员工唯一 uk)
    stop_date   DATE       NOT NULL,               -- 停薪日
    reason      VARCHAR(200) NOT NULL DEFAULT '',
    stopped     BOOLEAN    NOT NULL DEFAULT TRUE,  -- 恢复发薪 = 翻旗留痕
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_stop_emp ON hros_sal_stop (employee_id) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_stop IS '停薪名单 (员工唯一; stopped=TRUE 者刀5 生成计薪单时排除)';
