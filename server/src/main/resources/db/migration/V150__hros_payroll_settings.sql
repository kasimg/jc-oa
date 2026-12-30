-- =====================================================================
-- V150__hros_payroll_settings.sql — 薪酬「设置层」刀 (全量复刻刀1/10)
--   * hros_sal_company_settings 企业设置单行: 计薪周期默认月号区间/发薪日/发薪提醒
--     (提前天+接收人; 沙箱无定时器, 提醒字段只落配置面不自动发〔自研定案, 共识 Q10〕)/
--     自动同步社保·考勤开关 (原站 is_auto_sync_social=0 / is_auto_sync_atnd=1 实证
--     〔probe2〕)/试用期工资列显示/日工时 (原站 daily_time=8)/工资卡开户行/
--     司龄·工龄工资开关/三类打印单据开关 (入职薪资核定单/薪资调整确认单/停薪确认单)。
--   * hros_sal_min_wage 最低工资标准: 地区×金额台账 (原站 company_min_wage
--     list/create/update/delete 实证〔probe7〕), 供考勤计薪规则「扣款基数=最低工资」引用。
--   * hros_sal_tax_rule 计税规则字典: 四型 (工资薪金累计预扣/劳务报酬/非累计预扣/不计税,
--     原站 tax_rule 四行实证〔probe6〕; 词面自拟), 只读字典 (无写端点, 法定口径)。
--   * hros_sal_tax_bracket 税率级距表: 1 综合所得年度七档 / 2 劳务报酬三档 /
--     3 全年一次性奖金按月换算七档 (法定公法数据, 种子一次播定; 上限列 NULL = 无上界封顶档)。
--   * hros_sal_op_log 薪酬操作记录: 业务面留痕 (谁·对哪个对象·做了什么; 划界同 OpLogAspect:
--     sys_op_log = HTTP 写面, 本表 = 薪酬模块「操作记录」页数据面, 原站 operationlog 形态),
--     只插不改不删。
--   口径: 审计列/逻辑删照 V118 五表 (BaseEntity 六字段单源); 迁移号 V150 起顺延 (撞号让号)。
-- =====================================================================

CREATE TABLE hros_sal_company_settings (
    id                  BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    period_start_day    SMALLINT    NOT NULL DEFAULT 1  CHECK (period_start_day BETWEEN 1 AND 31),
    period_end_day      SMALLINT    NOT NULL DEFAULT 31 CHECK (period_end_day BETWEEN 1 AND 31),
    pay_day             SMALLINT    NOT NULL DEFAULT 10 CHECK (pay_day BETWEEN 1 AND 31),
    pay_remind_days     SMALLINT    NOT NULL DEFAULT 0  CHECK (pay_remind_days BETWEEN 0 AND 30), -- 0 = 不提醒
    pay_remind_user_ids JSONB       NOT NULL DEFAULT '[]'::jsonb,  -- 提醒接收人 sys_user id 数组
    auto_sync_social    BOOLEAN     NOT NULL DEFAULT FALSE, -- 自动同步社保个人缴纳进计薪单 (刀5 消费)
    auto_sync_attendance BOOLEAN    NOT NULL DEFAULT TRUE,  -- 自动同步考勤月报 (刀5 消费; 原站默认开)
    show_probation      BOOLEAN     NOT NULL DEFAULT TRUE,  -- 试用期工资列显示开关
    daily_hours         NUMERIC(4,1) NOT NULL DEFAULT 8 CHECK (daily_hours > 0 AND daily_hours <= 24),
    bank_name           VARCHAR(100) NOT NULL DEFAULT '', -- 工资卡开户行 (发放单/银行代发 CSV 刀6 消费)
    seniority_enabled   BOOLEAN     NOT NULL DEFAULT FALSE, -- 司龄工资计算开关 (津补贴规则刀3 消费)
    work_years_enabled  BOOLEAN     NOT NULL DEFAULT FALSE, -- 工龄工资计算开关
    print_offering      BOOLEAN     NOT NULL DEFAULT TRUE,  -- 入职薪资核定单打印开关
    print_adjust        BOOLEAN     NOT NULL DEFAULT TRUE,  -- 薪资调整确认单打印开关
    print_stop          BOOLEAN     NOT NULL DEFAULT TRUE,  -- 停薪确认单打印开关
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE hros_sal_company_settings IS '企业设置 (薪酬域全局单行; 发薪提醒只落配置不自动发——沙箱无定时器)';

CREATE TABLE hros_sal_min_wage (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    region     VARCHAR(50)  NOT NULL,                 -- 地区名 (未删行内唯一)
    amount     NUMERIC(10,2) NOT NULL CHECK (amount >= 0), -- 最低工资标准 (元/月)
    enabled    BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_min_wage_region ON hros_sal_min_wage (region) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_min_wage IS '最低工资标准 (地区台账; 考勤计薪规则扣款基数引用)';

CREATE TABLE hros_sal_tax_rule (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50) NOT NULL,                 -- 计税类型名 (词面自拟对齐原站四型)
    method     SMALLINT    NOT NULL CHECK (method BETWEEN 1 AND 4),
               -- 1 工资薪金累计预扣 / 2 劳务报酬定率减除 / 3 非累计预扣 / 4 不计税
    threshold  NUMERIC(12,2),                        -- 起征点/减除标准 (NULL = 无)
    sort_order INT         NOT NULL DEFAULT 0,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_tax_rule_name ON hros_sal_tax_rule (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_tax_rule IS '计税规则字典 (只读四型; 薪资组挂载计税方案刀3 消费)';

CREATE TABLE hros_sal_tax_bracket (
    id              BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    rule_method     SMALLINT    NOT NULL CHECK (rule_method BETWEEN 1 AND 3),
                    -- 1 综合所得年度七档 / 2 劳务报酬三档 / 3 全年一次性奖金按月换算七档
    seq             SMALLINT    NOT NULL CHECK (seq BETWEEN 1 AND 7),
    upper_amount    NUMERIC(14,2),                    -- 级距上限 (NULL = 封顶档无上界)
    rate            NUMERIC(5,4) NOT NULL,            -- 税率 (小数)
    quick_deduction NUMERIC(12,2) NOT NULL DEFAULT 0, -- 速算扣除数
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_tax_bracket ON hros_sal_tax_bracket (rule_method, seq) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_tax_bracket IS '税率级距表 (法定口径种子; 刀4 个税引擎与刀7 年终奖消费)';

CREATE TABLE hros_sal_op_log (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    module        SMALLINT    NOT NULL CHECK (module BETWEEN 1 AND 99), -- PayrollOpModuleEnum
    action        SMALLINT    NOT NULL CHECK (action BETWEEN 1 AND 99), -- PayrollOpActionEnum
    target        VARCHAR(100) NOT NULL DEFAULT '',   -- 对象名快照 (改前留名防改后对不上)
    detail        VARCHAR(200) NOT NULL DEFAULT '',   -- 补充摘要 (可空语义)
    operator_id   BIGINT,                             -- sys_user (会话取, 禁前端传)
    operator_name VARCHAR(50) NOT NULL DEFAULT '',    -- 操作人昵称快照
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_sal_op_log_module ON hros_sal_op_log (module, id DESC);
COMMENT ON TABLE hros_sal_op_log IS '薪酬操作记录 (业务面留痕, 只插不改不删; sys_op_log=HTTP 面)';

-- ==== 种子: 企业设置单行 + 计税字典四型 + 税率级距 17 档 + 最低工资演示两行 ====

INSERT INTO hros_sal_company_settings (period_start_day, period_end_day, pay_day, auto_sync_attendance, daily_hours)
VALUES (1, 31, 10, TRUE, 8.0);

INSERT INTO hros_sal_tax_rule (name, method, threshold, sort_order) VALUES
    ('工资薪金（累计预扣）', 1, 5000.00, 1),
    ('劳务报酬（定率减除）', 2,  800.00, 2),
    ('非累计预扣',           3,    NULL, 3),
    ('不计税',               4,    NULL, 4);

-- 综合所得年度七档 (应税所得上限, 税率, 速算扣除数)
INSERT INTO hros_sal_tax_bracket (rule_method, seq, upper_amount, rate, quick_deduction) VALUES
    (1, 1,  36000.00, 0.0300,     0.00),
    (1, 2, 144000.00, 0.1000,  2520.00),
    (1, 3, 300000.00, 0.2000, 16920.00),
    (1, 4, 420000.00, 0.2500, 31920.00),
    (1, 5, 660000.00, 0.3000, 52920.00),
    (1, 6, 960000.00, 0.3500, 85920.00),
    (1, 7,     NULL,  0.4500, 181920.00),
-- 劳务报酬三档 (减除后所得)
    (2, 1,  20000.00, 0.2000,     0.00),
    (2, 2,  50000.00, 0.3000,  2000.00),
    (2, 3,     NULL,  0.4000,  7000.00),
-- 全年一次性奖金按月换算七档
    (3, 1,   3000.00, 0.0300,     0.00),
    (3, 2,  12000.00, 0.1000,   210.00),
    (3, 3,  25000.00, 0.2000,  1410.00),
    (3, 4,  35000.00, 0.2500,  2660.00),
    (3, 5,  55000.00, 0.3000,  4410.00),
    (3, 6,  80000.00, 0.3500,  7160.00),
    (3, 7,     NULL,  0.4500, 15160.00);

INSERT INTO hros_sal_min_wage (region, amount) VALUES
    ('示例地区（城区）', 2590.00),
    ('示例地区（郊县）', 2050.00);
