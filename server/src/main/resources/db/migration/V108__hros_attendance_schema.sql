-- =====================================================================
-- V108__hros_attendance_schema.sql — hros 复刻四期「考勤」自研精简首刀
--   (无打卡硬件/WiFi/定位/排班/弹性制 —— 原站 attendance_type 1/2/100/98 四型只落
--    固定班制语义, 差异登记 recon/specs/attendance.md 回填)
--   * hros_att_group         考勤组: 单段上下班时刻 + 休息段 (留痕列, 一期不参与日结计算)
--                            + 工作日位图 (bit0=周一 .. bit6=周日, 31=单休周一至周五)
--                            + 圈定部门/员工 JSONB 回显列 —— 成员真值在 member 表,
--                            scope 列仅保存时快照 (原站绑任何卡方式后建组即 500 bug,
--                            写侧探测只抓到校验链, 组语义按自研裁剪)。
--   * hros_att_group_member  组-成员关联: 一人全库至多挂一组 (partial unique employee_id),
--                            换组须先摘 (写侧 ATT-1011)。
--   * hros_att_punch         打卡流水: work_date = punched_at 按 OaTime 东八区归属日物化列;
--                            source 恒 1 = 模拟手工补录 (无真实硬件卡)。
--   * hros_att_daily         日汇总: 仅工作日生成行 (非工作日清行); 迟到/早退判定锚点
--                            上班卡取最早「上班」卡、下班卡取最晚「下班」卡, 见实体注释;
--                            status 1正常/2迟到/3早退/4缺卡/5旷工/6请假 (已批假单冲抵)。
--   桥接列: hros_employee.sys_user_id (可空, 未删行内唯一) —— 审批侧参与者是 sys_user,
--   考勤日结需按员工反查「已批请假单」, 加桥接列是跨域只读联动前置〔自研定案〕;
--   personnel Java 代码不动, 列归属后续由该域吸收 (V109 随演示播种)。
--   口径: 逻辑删表唯一位一律「部分唯一索引 WHERE deleted = FALSE」(对齐 V100/V102/V104)。
-- =====================================================================

ALTER TABLE hros_employee ADD COLUMN sys_user_id BIGINT;
CREATE UNIQUE INDEX uk_hros_employee_sys_user ON hros_employee (sys_user_id)
    WHERE deleted = FALSE AND sys_user_id IS NOT NULL;
COMMENT ON COLUMN hros_employee.sys_user_id IS '账号桥接列 (sys_user.id, 可空) — 考勤日结冲抵已批假单前置, V109 演示播种';

CREATE TABLE hros_att_group (
    id                    BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    name                  VARCHAR(100) NOT NULL,   -- 组名 (未删行内唯一, 写侧 ATT-1002)
    work_start            TIME       NOT NULL,     -- 上班时刻 HH:mm
    work_end              TIME       NOT NULL,     -- 下班时刻 (一期不支持跨天班, CHECK 兜底)
    rest_start            TIME,                    -- 休息段起 (与 rest_end 成对)
    rest_end              TIME,
    workdays              SMALLINT   NOT NULL DEFAULT 31
        CHECK (workdays BETWEEN 1 AND 127),        -- 工作日位图 bit0=周一 .. bit6=周日
    enabled               BOOLEAN    NOT NULL DEFAULT TRUE,
    scope_department_ids  JSONB      NOT NULL DEFAULT '[]'::jsonb, -- 圈定部门 id 快照 (回显)
    scope_employee_ids    JSONB      NOT NULL DEFAULT '[]'::jsonb, -- 指定员工 id 快照 (回显)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE,
    CHECK (work_end > work_start),
    CHECK ((rest_start IS NULL) = (rest_end IS NULL))
);
CREATE UNIQUE INDEX uk_hros_att_group_name ON hros_att_group (name) WHERE deleted = FALSE;
COMMENT ON TABLE hros_att_group IS '考勤组 (固定班制单段班次, 软删; 卡方式/排班/弹性制一期不做)';

CREATE TABLE hros_att_group_member (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id    BIGINT NOT NULL,   -- hros_att_group
    employee_id BIGINT NOT NULL,   -- hros_employee
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
-- 一人只挂一组 (partial unique; 换组先摘, 代码闸 ATT-1011 + 此处兜底)
CREATE UNIQUE INDEX uk_hros_att_member_employee ON hros_att_group_member (employee_id)
    WHERE deleted = FALSE;
CREATE UNIQUE INDEX uk_hros_att_member_pair ON hros_att_group_member (group_id, employee_id)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_att_member_group ON hros_att_group_member (group_id);
COMMENT ON TABLE hros_att_group_member IS '考勤组成员 (员工×组 多对一, 软删)';

CREATE TABLE hros_att_punch (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT       NOT NULL,  -- hros_employee
    group_id    BIGINT,                 -- 打卡时刻所属组快照 (未挂组 = NULL, 不参与日结)
    work_date   DATE         NOT NULL,  -- 归属日 (punched_at 按 OaTime 东八区换算, 写侧物化)
    punch_type  SMALLINT     NOT NULL CHECK (punch_type IN (1, 2)), -- 1上班/2下班
    punched_at  TIMESTAMPTZ  NOT NULL,  -- 打卡时刻
    source      SMALLINT     NOT NULL DEFAULT 1 CHECK (source = 1), -- 恒 1 模拟补录 (硬件卡排除)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE INDEX idx_hros_att_punch_emp_date ON hros_att_punch (employee_id, work_date);
COMMENT ON TABLE hros_att_punch IS '打卡流水 (来源仅模拟补录; 同刻重复卡写侧显式拒 ATT-1020)';

CREATE TABLE hros_att_daily (
    id            BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id   BIGINT      NOT NULL, -- hros_employee
    group_id      BIGINT      NOT NULL, -- 日结所用考勤组快照 (重算即覆盖)
    work_date     DATE        NOT NULL,
    should_attend BOOLEAN     NOT NULL DEFAULT TRUE, -- 恒真占位 (仅工作日生成行, 弹性制预留)
    first_punch_at TIMESTAMPTZ,        -- 当日最早卡 (任意类型, 展示位)
    last_punch_at  TIMESTAMPTZ,        -- 当日最晚卡 (任意类型, 展示位)
    late_minutes  INT NOT NULL DEFAULT 0,  -- 迟到分钟 (最早上班卡 vs work_start; 缺上班卡侧记 0)
    early_minutes INT NOT NULL DEFAULT 0,  -- 早退分钟 (最晚下班卡 vs work_end; 缺下班卡侧记 0)
    status        SMALLINT NOT NULL CHECK (status IN (1, 2, 3, 4, 5, 6)),
                  -- 1正常/2迟到/3早退/4缺卡/5旷工/6请假(已批假单冲抵)
    leave_form_id BIGINT,               -- 冲抵的请假单 id (hros_approval_form, 只读联动留痕)
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_daily_emp_date ON hros_att_daily (employee_id, work_date)
    WHERE deleted = FALSE;
CREATE INDEX idx_hros_att_daily_date ON hros_att_daily (work_date);
COMMENT ON TABLE hros_att_daily IS '日汇总 (员工×日期, 重算幂等 upsert; 软删)';
