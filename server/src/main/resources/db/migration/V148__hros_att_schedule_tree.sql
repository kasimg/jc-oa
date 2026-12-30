-- =====================================================================
-- V148__hros_att_schedule_tree.sql — 考勤刀4「排班树」
--   ① hros_att_schedule 排班矩阵: 员工×日期×班次 (排班制组 attendance_type=2 的
--      日结班次锚; 固定制组不消费, 仍走挂接班次+工作日位图); 一人一日一班
--      (partial unique), 重铺幂等 upsert;
--   ② hros_att_schedule_plan 周期排班计划: 组×周循环班次序列 [shiftId×7] (周一起,
--      空位=null 休), 生效起始日取其所在周一起铺, 铺排引擎按启用计划把未来区间
--      物化到矩阵 (source=2); ③ 调换班单据复用审批域 form_type=30 (V145 已扩 CHECK),
--      ext: workDate/originShiftId/targetShiftId (+可选换班对象 swapUserId), 审批通过
--      回写改排班矩阵 (监听器接线)。
--   日结锚定案: 排班制组 = 矩阵行班次 (无排班日 = 休, 清行); 固定制组 = 挂接班次 +
--   位图/日历判定 (现状不变)。
-- =====================================================================

CREATE TABLE hros_att_schedule (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    employee_id BIGINT      NOT NULL,   -- hros_employee
    work_date   DATE        NOT NULL,
    shift_id    BIGINT      NOT NULL,   -- hros_att_shift (休息班=当日休)
    group_id    BIGINT      NOT NULL,   -- 派班组快照 (hros_att_group)
    source      SMALLINT    NOT NULL DEFAULT 1 CHECK (source IN (1, 2, 3)),
                -- 1手动排班 / 2周期计划铺排 / 3调换班
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
CREATE UNIQUE INDEX uk_hros_att_schedule_emp_date
    ON hros_att_schedule (employee_id, work_date) WHERE deleted = FALSE;
CREATE INDEX idx_hros_att_schedule_date ON hros_att_schedule (work_date);
COMMENT ON TABLE hros_att_schedule IS '排班矩阵 (员工×日期×班次, 重铺幂等; 排班制组日结锚, 软删)';

CREATE TABLE hros_att_schedule_plan (
    id          BIGINT GENERATED ALWAYS AS IDENTITY PRIMARY KEY,
    group_id    BIGINT       NOT NULL,   -- hros_att_group (排班制组)
    name        VARCHAR(100) NOT NULL,
    shift_seq   JSONB        NOT NULL DEFAULT '[]'::jsonb,
                -- 周循环班次序列 [shiftId×7] (周一起, null=休)
    start_date  DATE         NOT NULL,   -- 生效起始日 (取其所在周一起铺)
    enabled     BOOLEAN      NOT NULL DEFAULT TRUE,
    created_by BIGINT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    updated_by BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT now(),
    deleted    BOOLEAN NOT NULL DEFAULT FALSE
);
COMMENT ON COLUMN hros_att_schedule_plan.shift_seq IS '周循环班次序列 [shiftId×7] (周一起, null=休)';
COMMENT ON TABLE hros_att_schedule_plan IS '周期排班计划 (组×周循环序列, 启用期铺排, 软删)';
