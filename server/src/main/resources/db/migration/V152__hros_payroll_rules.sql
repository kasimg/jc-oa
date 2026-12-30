-- =====================================================================
-- V152__hros_payroll_rules.sql — 薪酬「计薪规则六族」刀 (全量复刻刀3/10)
--   * hros_sal_group 扩列: 计算方式 (1 正算=日工资×计薪天数累加 / 2 反算=月工资−缺勤折算扣减 /
--     3 混合=全月在职反算、入离职正算, 原站 groupAdd bundle 语义) + 月计薪时长四档
--     (1 应出勤天数 / 2 应出勤+法定节假日 / 3 自定义默认 21.75 / 4 应出勤工时) + 转正调薪
--     月规则三档 (1 按转正后 / 2 按转正前 / 3 前后分段) + 计税方式挂载 (1~4, V150 字典码)。
--   * hros_sal_att_rule    考勤计薪规则 (每组一行): 扣款基数三档 (1 最低工资引用/2 固定金额/
--     3 计薪基数) × 扣款百分比 + 迟到/早退/缺卡单次扣额 + 请假扣减口径两档 (1 全按日工资 /
--     2 仅不带薪假种扣, 刀5 联动假种字典 has_salary 消费)。
--     〔划界〕原站加班时薪字段不建模 —— 本仓加班补偿走审批「折调休假」口径 (attendance 域
--     V145 回写), 加班费不进算薪引擎。
--   * hros_sal_allowance   津补贴规则: 名称×适用岗位 (null = 全员) ×对应工资项目×固定月额;
--     刀5 生成时按员工岗位自动预填月度单列值。司龄/工龄工资 = 企业设置两开关 (V150),
--     不另设规则表 (开关+固定额形态, 生成时按入职年数×档额由月度录值承担)。
--   * hros_sal_perf_plan   绩效方案: 名称×对应工资项目 (月度录值承担数值, 方案只定列)。
--   * hros_sal_piece_product 计件产品库: 名称×单位×单价; hros_sal_piece_plan 计件方案
--     (名称×对应项目, 月度录数量×单价承担数值)。
--   * hros_sal_time_plan   计时方案: 名称×对应项目×时薪 (刀5 按月计薪工时×时薪折算, 划界:
--     本仓月计薪工时 = custom_days×daily_hours 静态口径, 不接考勤工时明细)。
--   口径: 五新表软删审计列照 V150; 方案「定义+月度录值」轻台账形态 (共识 Q4), 方案本体不写引擎公式。
-- =====================================================================

ALTER TABLE hros_sal_group
    ADD COLUMN calc_mode          SMALLINT     NOT NULL DEFAULT 3 CHECK (calc_mode IN (1, 2, 3)),
    ADD COLUMN month_days_mode    SMALLINT     NOT NULL DEFAULT 3 CHECK (month_days_mode IN (1, 2, 3, 4)),
    ADD COLUMN custom_days        NUMERIC(5,2) NOT NULL DEFAULT 21.75 CHECK (custom_days > 0),
    ADD COLUMN formal_adjust_mode SMALLINT     NOT NULL DEFAULT 1 CHECK (formal_adjust_mode IN (1, 2, 3)),
    ADD COLUMN tax_method         SMALLINT     NOT NULL DEFAULT 1 CHECK (tax_method IN (1, 2, 3, 4));
COMMENT ON COLUMN hros_sal_group.calc_mode IS '计算方式 1 正算/2 反算/3 混合 (原站 groupAdd bundle 语义)';
COMMENT ON COLUMN hros_sal_group.month_days_mode IS '月计薪时长 1 应出勤天数/2 +法定节假日/3 自定义/4 应出勤工时';
COMMENT ON COLUMN hros_sal_group.formal_adjust_mode IS '转正调薪月规则 1 按转正后/2 按转正前/3 前后分段';
COMMENT ON COLUMN hros_sal_group.tax_method IS '计税方式 (V150 hros_sal_tax_rule.method 码)';

CREATE TABLE hros_sal_att_rule (
    id                BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id          BIGINT      NOT NULL,      -- hros_sal_group (每组一行, uk 兜底)
    deduct_base       SMALLINT    NOT NULL DEFAULT 3 CHECK (deduct_base IN (1, 2, 3)),
                      -- 1 最低工资 (min_wage_id 引用) / 2 固定金额 (fixed_amount) / 3 计薪基数
    min_wage_id       BIGINT,                    -- hros_sal_min_wage (base=1 必填, SAL-1071)
    fixed_amount      NUMERIC(10,2),             -- base=2 消费
    percent           NUMERIC(5,4) NOT NULL DEFAULT 1.0000 CHECK (percent > 0), -- 扣款百分比
    late_deduct       NUMERIC(10,2) NOT NULL DEFAULT 20,   -- 迟到单次扣额
    early_deduct      NUMERIC(10,2) NOT NULL DEFAULT 20,   -- 早退单次扣额
    miss_card_deduct  NUMERIC(10,2) NOT NULL DEFAULT 50,   -- 缺卡单次扣额
    leave_deduct_mode SMALLINT    NOT NULL DEFAULT 1 CHECK (leave_deduct_mode IN (1, 2)),
                      -- 1 全部按日工资扣 / 2 仅不带薪假种扣 (刀5 联动假种 has_salary)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_att_rule_group ON hros_sal_att_rule (group_id) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_att_rule IS '考勤计薪规则 (每组一行; 刀5 考勤折算口径单源, 接管旧硬编码三闸值)';

CREATE TABLE hros_sal_allowance (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          VARCHAR(50)  NOT NULL,
    position_id   BIGINT,                      -- hros_position (null = 全员适用)
    item_id       BIGINT       NOT NULL,       -- hros_sal_item (进月度单的列)
    amount        NUMERIC(10,2) NOT NULL CHECK (amount >= 0),
    enabled       BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_sal_allowance_position ON hros_sal_allowance (position_id);
COMMENT ON TABLE hros_sal_allowance IS '津补贴规则 (岗位适用×项目×固定月额; 刀5 生成自动预填)';

CREATE TABLE hros_sal_perf_plan (
    id       BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name     VARCHAR(50) NOT NULL,
    item_id  BIGINT      NOT NULL,             -- hros_sal_item
    remark   VARCHAR(200) NOT NULL DEFAULT '',
    enabled  BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted  BOOLEAN NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE hros_sal_perf_plan IS '绩效方案 (定义列; 数值月度录值承担 —— 共识 Q4 轻台账形态)';

CREATE TABLE hros_sal_piece_product (
    id    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name  VARCHAR(50)  NOT NULL,
    unit  VARCHAR(20)  NOT NULL DEFAULT '',
    price NUMERIC(12,2) NOT NULL DEFAULT 0 CHECK (price >= 0),
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted  BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_piece_product_name ON hros_sal_piece_product (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_piece_product IS '计件产品库 (名称×单位×单价; 计件录值数量×单价)';

CREATE TABLE hros_sal_piece_plan (
    id      BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name    VARCHAR(50) NOT NULL,
    item_id BIGINT      NOT NULL,              -- hros_sal_item
    enabled BOOLEAN     NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted  BOOLEAN NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE hros_sal_piece_plan IS '计件方案 (定义列; 数值 = 计件产品数量×单价 月度录值)';

CREATE TABLE hros_sal_time_plan (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name        VARCHAR(50)  NOT NULL,
    item_id     BIGINT       NOT NULL,         -- hros_sal_item
    hourly_wage NUMERIC(10,2) NOT NULL DEFAULT 0 CHECK (hourly_wage >= 0),
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
COMMENT ON TABLE hros_sal_time_plan IS '计时方案 (时薪×月计薪工时折算, 工时 = custom_days×daily_hours 静态口径)';
