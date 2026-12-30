-- =====================================================================
-- V146__hros_leave_management_tree.sql — 考勤刀3「假期管理树」
--   ① hros_leave_type 假种字典 (14 种, 码位对齐原站 vacation_type_list 实测:
--      事假1/短期病假2/年假5/调休假6/产假7…; V113 临时码位 1年假/2调休/3事假/4病假
--      换轨: 1→5 2→6 3→1 4→2, 存量三表数据迁移在案);
--   ② 假种数据迁移: hros_approval_form.leave_type / hros_leave_balance.leave_type /
--      (日结 leave_portion 不涉假种) 按映射改写;
--   ③ hros_leave_schema 假期方案 (每假种一版轻量方案): 有效期模式(自然年/入职日顺延)
--      + 自动发放开关 + 年资档 JSONB [{minYears, days}] (单档年资规则, 定案口径);
--   ④ hros_leave_balance_log 余额变动流水 (翻 V113 案定案落地): append-only,
--      change_type 1发放/2扣减/3调整/4清零/5加班转入/6销假回滚, days 带符号,
--      source_form_id 审批单留痕 —— 余额读口径改「授予落表 + 流水派生已用」,
--      取代 V113「读时现算已批假单 FIFO」;
--   ⑤ hros_leave_balance 扩 days DECIMAL(6,1) (半天粒度, 原 granted_days INT 保留兼容,
--      新列为准); ⑥ 打卡月报 leave_days 消费不变 (读日结)。
--   回写接线 (AttendanceApprovalWriteBackNotifier 扩): 请假通过→扣减流水 (has_balance
--   假种), 加班通过→调休转入流水, 销假通过→按 ext.originFormId 回滚原扣减。
-- =====================================================================

-- ① 假种字典
CREATE TABLE hros_leave_type (
    code        SMALLINT     NOT NULL,   -- 假种码 (对齐原站 type_value, 未删行内唯一)
    name        VARCHAR(50)  NOT NULL,
    has_salary  BOOLEAN      NOT NULL DEFAULT TRUE,   -- 是否带薪
    has_balance BOOLEAN      NOT NULL DEFAULT FALSE,  -- 是否有余额 (额度假种)
    unit        SMALLINT     NOT NULL DEFAULT 1 CHECK (unit IN (1, 2)),  -- 1天/2小时
    color       VARCHAR(20),
    sort_order  INT          NOT NULL DEFAULT 100,
    is_default  BOOLEAN      NOT NULL DEFAULT FALSE,  -- 发起请假默认选中
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_leave_type_code ON hros_leave_type (code) WHERE deleted = FALSE;
COMMENT ON TABLE hros_leave_type IS '假期类型字典 (14 种, 码位对齐原站 vacation_type_list, 软删)';

INSERT INTO hros_leave_type (code, name, has_salary, has_balance, unit, sort_order, is_default) VALUES
    (1,  '事假',   FALSE, FALSE, 1, 10,  FALSE),
    (2,  '短期病假', TRUE,  FALSE, 1, 20,  FALSE),
    (3,  '其他',   TRUE,  FALSE, 1, 30,  FALSE),
    (4,  '路途假',  TRUE,  FALSE, 1, 40,  FALSE),
    (5,  '年假',   TRUE,  TRUE,  1, 50,  TRUE),
    (6,  '调休假',  TRUE,  TRUE,  1, 60,  FALSE),
    (7,  '产假',   TRUE,  FALSE, 1, 70,  FALSE),
    (8,  '陪产假',  TRUE,  FALSE, 1, 80,  FALSE),
    (9,  '婚假',   TRUE,  FALSE, 1, 90,  FALSE),
    (10, '丧假',   TRUE,  FALSE, 1, 100, FALSE),
    (11, '育儿假',  TRUE,  FALSE, 1, 110, FALSE),
    (12, '产检假',  TRUE,  FALSE, 1, 120, FALSE),
    (13, '哺乳假',  TRUE,  FALSE, 2, 130, FALSE),
    (14, '医疗期',  TRUE,  FALSE, 1, 140, FALSE);

-- ② 存量假种码位换轨 (V113 临时码 → 原站码): 1年假→5 / 2调休→6 / 3事假→1 / 4病假→2
--    先删旧值域 CHECK (IN 1~4) 再迁数据 —— 5/6 码会撞旧 CHECK; 新 CHECK 收尾兜 1~14
ALTER TABLE hros_approval_form DROP CONSTRAINT hros_approval_form_leave_type_check;
UPDATE hros_approval_form SET leave_type = 5 WHERE leave_type = 1;
UPDATE hros_approval_form SET leave_type = 6 WHERE leave_type = 2;
UPDATE hros_approval_form SET leave_type = 1 WHERE leave_type = 3;
UPDATE hros_approval_form SET leave_type = 2 WHERE leave_type = 4;
ALTER TABLE hros_approval_form
    ADD CONSTRAINT hros_approval_form_leave_type_check CHECK (leave_type IS NULL OR leave_type BETWEEN 1 AND 14);

ALTER TABLE hros_leave_balance DROP CONSTRAINT hros_leave_balance_leave_type_check;
UPDATE hros_leave_balance SET leave_type = 5 WHERE leave_type = 1;
UPDATE hros_leave_balance SET leave_type = 6 WHERE leave_type = 2;
UPDATE hros_leave_balance SET leave_type = 1 WHERE leave_type = 3;
UPDATE hros_leave_balance SET leave_type = 2 WHERE leave_type = 4;
ALTER TABLE hros_leave_balance
    ADD CONSTRAINT hros_leave_balance_leave_type_check CHECK (leave_type BETWEEN 1 AND 14);

-- ③ 假期方案 (每假种至多一版)
CREATE TABLE hros_leave_schema (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    leave_type    SMALLINT    NOT NULL,   -- 假种 (hros_leave_type.code, 未删行内唯一)
    name          VARCHAR(100) NOT NULL,
    expiry_mode   SMALLINT    NOT NULL DEFAULT 1 CHECK (expiry_mode IN (1, 2)),
                  -- 1自然年 (跨年清零) / 2入职日顺延 (12 个月有效)
    auto_grant    BOOLEAN     NOT NULL DEFAULT FALSE,  -- 年资自动发放开关
    seniority_tiers JSONB     NOT NULL DEFAULT '[]'::jsonb,
                  -- 年资档 [{minYears: 1, days: 5}, ...] (minYears 升序, 命中最高档)
    priority      INT         NOT NULL DEFAULT 100,
    enabled       BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_leave_schema_type ON hros_leave_schema (leave_type) WHERE deleted = FALSE;
COMMENT ON TABLE hros_leave_schema IS '假期方案 (发放规则轻量版: 有效期/年资档/开关, 每假种一版, 软删)';

-- ④ 余额变动流水 (append-only: 禁 UPDATE/DELETE 由 check-standards 表名尾缀 *_log 拦)
CREATE TABLE hros_leave_balance_log (
    id             BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id    BIGINT       NOT NULL,  -- hros_employee
    leave_type     SMALLINT     NOT NULL,  -- 假种码 (hros_leave_type.code)
    stat_year      INT          NOT NULL,
    change_type    SMALLINT     NOT NULL CHECK (change_type IN (1, 2, 3, 4, 5, 6)),
                   -- 1发放/2扣减/3调整/4清零/5加班转入/6销假回滚
    days           NUMERIC(6,1) NOT NULL,  -- 带符号变动量 (扣减为负)
    balance_after  NUMERIC(6,1),           -- 变动后剩余 (写侧快照, 对账位)
    source_form_id BIGINT,                 -- 关联审批单 (hros_approval_form, 回写留痕)
    remark         VARCHAR(200),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_leave_balance_log_emp
    ON hros_leave_balance_log (employee_id, leave_type, stat_year);
COMMENT ON TABLE hros_leave_balance_log IS '假期余额变动流水 (append-only, 已用/剩余派生源, 翻 V113 定案)';

-- ⑤ 授予表扩半天粒度列 (granted_days INT 保留, granted_days_new 为准; 过渡期读口兼容)
ALTER TABLE hros_leave_balance ADD COLUMN granted_days_new NUMERIC(6,1);
COMMENT ON COLUMN hros_leave_balance.granted_days_new IS '授予额度 (半天粒度; V146 起为准, granted_days 整天列冻结兼容)';
