-- =====================================================================
-- V157__hros_payroll_payslip_send.sql — 薪酬「电子工资条」刀 (全量复刻刀8/10)
--   * hros_sal_slip_batch 工资条发放批 (原站 hr_payslip 形态, 发放渠道仅站内信):
--     批 = 年×月×薪资组范围 (从已确认月度单拷列值快照), 状态机 1 未发送 → 2 已发送
--     (发送 = 逐员工站内信, jump_url 指门户我的工资条); 未发送可删, 已发送拒删。
--   * hros_sal_slip_row 工资条行 (批×员工唯一): 列值快照 + 三金额 + 自助确认状态机
--     0 未确认 / 1 已确认 / 2 有异议 (确认后仍可转异议); 反馈文本 + HR 标记已处理。
--   * 与 V155 hros_sal_payslip (发放批行) 分表: 「发放到账」与「告知员工」两语义,
--     原站 payoff 与 hr_payslip 亦为两服务, 不混表。
--   * 门户自助两写点 payroll.slip.self (确认/异议) 照 V112 双轨播种
--     (sys_field_data 载体行整行重写 + sys_menu 按钮行 + sys_role_menu 链)。
--   〔自研定案〕原站定时发送 scheduled_payslip/微信/短信/邮件渠道不复刻 (Q15 排除维持);
--     反馈统计读面 (statistic.month/year) 以 slip-stats 读键聚合出。
-- =====================================================================

CREATE TABLE hros_sal_slip_batch (
    id         BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name       VARCHAR(50) NOT NULL,                 -- 批名 (未删行内唯一, 「X月工资条」自拟)
    stat_year  SMALLINT    NOT NULL CHECK (stat_year BETWEEN 1970 AND 2100),
    stat_month SMALLINT    NOT NULL CHECK (stat_month BETWEEN 1 AND 12),
    status     SMALLINT    NOT NULL DEFAULT 1 CHECK (status IN (1, 2)),
    sent_at    TIMESTAMPTZ,                          -- 发送时间 (置已发送时写)
    slip_count INT         NOT NULL DEFAULT 0,       -- 批行数快照 (建批时写定)
    remark     VARCHAR(200) NOT NULL DEFAULT '',
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_slip_batch_name ON hros_sal_slip_batch (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_sal_slip_batch IS '工资条发放批 (行见 hros_sal_slip_row.batch_id; 站内信渠道)';

CREATE TABLE hros_sal_slip_row (
    id               BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    batch_id         BIGINT      NOT NULL,
    employee_id      BIGINT      NOT NULL,
    monthly_id       BIGINT,                           -- 来源已确认月度单
    group_id         BIGINT,                           -- 来源薪资组快照
    template_id      BIGINT,                           -- 来源模板快照
    gross_amount     NUMERIC(12,2) NOT NULL DEFAULT 0,
    tax_amount       NUMERIC(12,2) NOT NULL DEFAULT 0,
    net_amount       NUMERIC(12,2) NOT NULL DEFAULT 0,
    item_values      JSONB NOT NULL DEFAULT '[]'::jsonb, -- 列值快照 ([{itemId,itemName,amount}])
    confirm_status   SMALLINT NOT NULL DEFAULT 0 CHECK (confirm_status IN (0, 1, 2)),
    confirmed_at     TIMESTAMPTZ,
    feedback_text    VARCHAR(500) NOT NULL DEFAULT '',
    feedback_at      TIMESTAMPTZ,
    feedback_handled BOOLEAN NOT NULL DEFAULT FALSE,   -- HR 标记已处理
    handled_at       TIMESTAMPTZ,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_sal_slip_row ON hros_sal_slip_row (batch_id, employee_id) WHERE deleted = FALSE;
CREATE INDEX idx_hros_sal_slip_row_employee ON hros_sal_slip_row (employee_id);
COMMENT ON TABLE hros_sal_slip_row IS '工资条行 (员工×批; 自助确认 0 未确认/1 已确认/2 有异议)';

-- 1) sysadmin.role 载体行整行重写 (V121 现值 + 新自助点, 照 V112 双轨纪律)
UPDATE sys_field_data SET data =
  '{"base":"employee","points":["menu:approval","approval.form.apply","approval.form.review","attendance.punch.self","menu:my-attendance","menu:my-requests","attendance.confirm.self","menu:my-payslip","payroll.slip.self"]}'::jsonb
 WHERE biz_object = 'sysadmin.role'
   AND biz_id = (SELECT id FROM sys_role WHERE role_key = 'approval_staff');

-- 2) 自助点进 sys_menu 树 (挂我的工资条页下; component 留痕)
-- 并入母仓链同步: 母仓 V78~V81 曾显式 id 插共享表, 序列可能滞后 max(id), 取号前先对齐
SELECT setval('sys_menu_id_seq', GREATEST((SELECT COALESCE(max(id), 0) FROM sys_menu), 1));

INSERT INTO sys_menu (parent_id, name, menu_type, perms, order_num)
SELECT m.id, '工资条确认反馈', 2, 'payroll.slip.self', 10 FROM sys_menu m WHERE m.perms = 'menu:my-payslip';

-- 3) 挂 approval_staff 角色 (若依 perms 轨)
INSERT INTO sys_role_menu (role_id, menu_id)
SELECT r.id, m.id
  FROM sys_role r, sys_menu m
 WHERE r.role_key = 'approval_staff'
   AND m.perms = 'payroll.slip.self';
