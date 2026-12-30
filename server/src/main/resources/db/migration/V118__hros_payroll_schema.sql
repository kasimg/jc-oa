-- =====================================================================
-- V118__hros_payroll_schema.sql — hros 复刻「薪酬第一刀: 配置面」自研精简首刀
--   (两轨并一按旧轨建模, 规格 recon/specs/payroll.md §5 裁剪建议; 算薪引擎 = 第二刀,
--    本刀只落「定义面 + 组」两张可写 + 计薪单/发放单两张壳表结构, 单据不流转)
--   * hros_sal_item          工资项目: 类别 1 应发 / 2 扣项 + 样本四布尔属性
--                            (参与应发/计税/参与实发/参与企业成本, payroll.md §2.2 全取证)
--                            + is_system 系统字段标记 (系统项目禁删 SAL-1005, 只由播种产生,
--                            写侧恒 false〔自研定案: 防客户端自封「系统」绕过删除守卫〕)。
--   * hros_sal_template      工资表模板: item_ids JSONB 有序数组 = 列定义快照
--                            (原站「模板=月份工资表的列定义」§2.2; 上限 50 项不做〔权益闸属原站
--                            商业限制, 自研裁剪〕; 模板被组引用拒删 SAL-1013)。
--   * hros_sal_group         薪资组: 名称(≤15 字原站口径 bundle)/发薪日/计薪周期月号区间
--                            (start..end, 允许跨月口径 21→20 不校验大小, payroll.md §2.1 实证
--                            周期为月号对)/模板外键/圈定部门 JSONB 快照/启用。
--                            〔自研定案〕计算方式(正算/反算)、月计薪时长、转正调薪规则、
--                            计税/考勤/津补贴/绩效/计件/计时六方案挂载全部后置第二刀 —— 本刀不建列
--                            (宁缺毋滥; 方案实体本身也不建, 仅留 template 一维)。
--   * hros_sal_group_member  组-成员关联: 一人全库至多挂一薪资组 (partial unique employee_id,
--                            风格照 hros_att_group_member V108; 换组先摘 SAL-1031)。
--   * hros_sal_monthly       月度计薪单壳 (员工×月): 状态列先建不流转 (CHECK 1~9,
--                            枚举语义第二刀定), group/template 快照列预留。〔本刀零 Java 读写〕
--   * hros_sal_payslip       发放单壳 (员工×月): net_pay/tax_amount 占位列
--                            (NUMERIC 12,2 BigDecimal 口径, 红线 5)。〔本刀零 Java 读写〕
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102/V108/V116);
--   跨表逻辑外键不加 DB FK 约束 (同考勤/招聘口径)。
-- =====================================================================

CREATE TABLE hros_sal_item (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name          VARCHAR(50) NOT NULL,                -- 项目名 (未删行内唯一, 写侧 SAL-1002)
    category      SMALLINT    NOT NULL CHECK (category IN (1, 2)), -- 1 应发 / 2 扣项
    is_system     BOOLEAN     NOT NULL DEFAULT FALSE,  -- 系统字段标记 (V119 播种四条; 禁删 SAL-1005)
    include_gross BOOLEAN     NOT NULL DEFAULT TRUE,   -- 参与应发计算 (样本四属性①)
    taxable       BOOLEAN     NOT NULL DEFAULT FALSE,  -- 计税 (样本四属性②)
    include_net   BOOLEAN     NOT NULL DEFAULT TRUE,   -- 参与实发计算 (样本四属性③)
    include_cost  BOOLEAN     NOT NULL DEFAULT FALSE,  -- 参与企业成本 (样本四属性④)
    sort_order    INT         NOT NULL DEFAULT 0 CHECK (sort_order BETWEEN 0 AND 9999),
    enabled       BOOLEAN     NOT NULL DEFAULT TRUE,   -- 停用拦模板新引用第二刀再收紧, 本刀仅展示位
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_item_name ON hros_sal_item (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_item IS '工资项目 (定义面; 软删; 系统项目由播种产生且禁删)';

CREATE TABLE hros_sal_template (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50) NOT NULL,                   -- 模板名 (未删行内唯一, 写侧 SAL-1011)
    item_ids   JSONB       NOT NULL DEFAULT '[]'::jsonb, -- 列定义快照: 项目 id 字符串有序数组
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_template_name ON hros_sal_template (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_template IS '工资表模板 (项目列序 JSONB; 软删; 被薪资组引用拒删 SAL-1013)';

CREATE TABLE hros_sal_group (
    id                 BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name               VARCHAR(50) NOT NULL,           -- 组名 ≤15 字 (原站 bundle 口径; 未删行内唯一 SAL-1021)
    pay_day            SMALLINT    NOT NULL CHECK (pay_day BETWEEN 1 AND 31), -- 发薪日 (月号)
    period_start_day   SMALLINT    NOT NULL DEFAULT 1 CHECK (period_start_day BETWEEN 1 AND 31), -- 计薪周期起 (月号, 允许跨月)
    period_end_day     SMALLINT    NOT NULL DEFAULT 31 CHECK (period_end_day BETWEEN 1 AND 31),  -- 计薪周期止
    template_id        BIGINT      NOT NULL,           -- hros_sal_template (逻辑外键; 查无 SAL-1022)
    scope_department_ids JSONB     NOT NULL DEFAULT '[]'::jsonb, -- 圈定部门 id 快照 (仅回显, 成员真值单源 member 表)
    enabled            BOOLEAN     NOT NULL DEFAULT TRUE,        -- 停用拦新挂组员 (SAL-1025)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_group_name ON hros_sal_group (name) WHERE deleted = FALSE;
CREATE INDEX idx_hros_sal_group_template ON hros_sal_group (template_id);
COMMENT ON TABLE hros_sal_group IS '薪资组 (模板×发薪日×计薪周期口径; 软删; 正算/反算等六方案列后置第二刀)';

CREATE TABLE hros_sal_group_member (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id    BIGINT NOT NULL,   -- hros_sal_group
    employee_id BIGINT NOT NULL,   -- hros_employee
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 一人只挂一组 (partial unique; 换组先摘, 代码闸 SAL-1031 + 此处兜底; 照考勤 V108 口径)
CREATE UNIQUE INDEX uk_hros_sal_member_employee ON hros_sal_group_member (employee_id)
    WHERE deleted = FALSE;
CREATE UNIQUE INDEX uk_hros_sal_member_pair ON hros_sal_group_member (group_id, employee_id)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_sal_member_group ON hros_sal_group_member (group_id);
COMMENT ON TABLE hros_sal_group_member IS '薪资组成员 (员工×组 多对一, 软删)';

-- ==== 以下两张为第二刀预留的壳表 (本刀不建 Java 实体/mapper —— YAGNI 红线 H, 只钉结构) ====

CREATE TABLE hros_sal_monthly (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT   NOT NULL,  -- hros_employee
    stat_year   SMALLINT NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month  SMALLINT NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    group_id    BIGINT,             -- 计薪时所属薪资组快照 (第二刀写入)
    template_id BIGINT,             -- 计薪所用模板快照 (第二刀写入)
    status      SMALLINT NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 9),
                -- 状态位先建不流转〔自研定案: 原站 company_month/status 枚举未取证 payroll.md §5 缺口3〕
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_monthly_emp_period
    ON hros_sal_monthly (employee_id, stat_year, stat_month) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_monthly IS '月度计薪单壳 (员工×月; 算薪引擎第二刀填充)';

CREATE TABLE hros_sal_payslip (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT      NOT NULL,  -- hros_employee
    stat_year   SMALLINT    NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month  SMALLINT    NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    net_pay     NUMERIC(12,2) NOT NULL DEFAULT 0, -- 实发占位 (BigDecimal 口径, 红线 5)
    tax_amount  NUMERIC(12,2) NOT NULL DEFAULT 0, -- 个税占位
    status      SMALLINT    NOT NULL DEFAULT 1 CHECK (status BETWEEN 1 AND 9),
                -- 发放单状态先建不流转 (原站 pay_record/status 枚举未取证, 第二刀定)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_payslip_emp_period
    ON hros_sal_payslip (employee_id, stat_year, stat_month) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_payslip IS '发放单壳 (员工×月; 实发/个税占位; 单据流转第二刀)';
