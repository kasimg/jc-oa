-- =====================================================================
-- V199__hros_att_grid_monthly_columns.sql — 工资考勤全链刀② 「考勤网格·月报·封账」列落地
--   依据 docs/任务计划-工资考勤全链-2026-11-02.md §3 A/C/E 与 §4 刀②「月报读契约」(列名与刀①钉死, 不可改)。
--
--   ① hros_att_monthly 契约列 (刀① 算薪只读本表, 全部 NOT NULL DEFAULT 0 — 重算幂等 upsert 覆盖):
--      personal_leave_minutes / personal_leave_days NUMERIC(6,3) = 事假 min 与 Σ(当日事假min ÷ 当日班次全天min) (A3/A4/D4);
--      sick_leave_minutes / sick_leave_days 同式 (D5); leave_minutes = 总请假 min **不含年假** (D3/G7);
--      overtime_minutes = 入账加班 min (= 审批通过且下班卡已有时 1:1 转入调休的分钟, C2);
--      overtime_pay_minutes = 封账折钱 min (封账时当月调休余额剩余 → 本列并清零余额, 未封账恒 0, C4);
--      trip_minutes = 公差 min (出差/外出审批通过回写, E2)。
--   ② 封账三态 (G8, v8 §6): archive_status 1=草稿 / 2=封账待财务 / 3=已落档 (AttendanceArchiveStatusEnum),
--      archived_at = 财务审批通过落档时刻; pay_settled_at = 调休折钱已结算标记 (重封账不重复折钱, 总计划 §7)。
--      confirm_status (V117 员工确认 0/1) 保留兼容; 锁语义 = confirm_status=1 OR archive_status>=2 (ATT-1043/1082 同码)。
--   ③ hros_att_daily 网格列 (E1 人×日格的数据面): leave_minutes (当日请假 min, 班次派生 全天/上午/下午 或 ext.hours),
--      leave_type (假种快照, 网格显「年/事/病/调」), overtime_minutes (当日入账加班 min, 读 调休转入流水),
--      trip_minutes (公差 min = 当日班次全天 min), shift_minutes (当日班次全天 min 快照, 折天分母 A3)。
--   口径: 加列全部带 DEFAULT, 存量行无需回填 (下次重算即覆盖); 月报聚合改 Java 单源
--   (AttendanceMonthlyAggSupport), 迟到计次换 G1 口径 (≥5 分钟记 1 次; 1–4 分钟连续 3 工作日记 1 次)。
-- =====================================================================

-- ① 月报契约列
ALTER TABLE hros_att_monthly
    ADD COLUMN personal_leave_minutes INT          NOT NULL DEFAULT 0,
    ADD COLUMN personal_leave_days    NUMERIC(6,3) NOT NULL DEFAULT 0,
    ADD COLUMN sick_leave_minutes     INT          NOT NULL DEFAULT 0,
    ADD COLUMN sick_leave_days        NUMERIC(6,3) NOT NULL DEFAULT 0,
    ADD COLUMN leave_minutes          INT          NOT NULL DEFAULT 0,
    ADD COLUMN overtime_minutes       INT          NOT NULL DEFAULT 0,
    ADD COLUMN overtime_pay_minutes   INT          NOT NULL DEFAULT 0,
    ADD COLUMN trip_minutes           INT          NOT NULL DEFAULT 0;
COMMENT ON COLUMN hros_att_monthly.personal_leave_minutes IS '事假分钟 (Σ 当月事假日 leave_minutes; 刀①算薪读)';
COMMENT ON COLUMN hros_att_monthly.personal_leave_days IS '事假折天 = Σ(当日事假min ÷ 当日班次全天min), 三位小数 (A3/A4)';
COMMENT ON COLUMN hros_att_monthly.sick_leave_minutes IS '病假分钟 (Σ 当月病假日 leave_minutes)';
COMMENT ON COLUMN hros_att_monthly.sick_leave_days IS '病假折天 = Σ(当日病假min ÷ 当日班次全天min), 三位小数';
COMMENT ON COLUMN hros_att_monthly.leave_minutes IS '总请假分钟, 不含年假 (D3/G7; 模板列头「请假/min」)';
COMMENT ON COLUMN hros_att_monthly.overtime_minutes IS '入账加班分钟 = 当月 1:1 转入调休的分钟 (C2; 模板列头「加班/min」)';
COMMENT ON COLUMN hros_att_monthly.overtime_pay_minutes IS '封账折钱分钟 = 封账时调休余额剩余 (C4); 未封账 0; 算薪 ÷60 × 加班时薪';
COMMENT ON COLUMN hros_att_monthly.trip_minutes IS '公差分钟 (出差/外出审批通过回写, E2)';

-- ② 封账三态 + 落档/结算时刻
ALTER TABLE hros_att_monthly
    ADD COLUMN archive_status SMALLINT NOT NULL DEFAULT 1 CHECK (archive_status IN (1, 2, 3)),
    ADD COLUMN archived_at    TIMESTAMPTZ,
    ADD COLUMN pay_settled_at TIMESTAMPTZ;
COMMENT ON COLUMN hros_att_monthly.archive_status IS '封账态 (1=草稿/2=封账待财务/3=已落档; AttendanceArchiveStatusEnum; ≥2 锁日结重算与补录)';
COMMENT ON COLUMN hros_att_monthly.archived_at IS '财务审批通过落档时刻 (archive_status=3 时有值; 解封清空)';
COMMENT ON COLUMN hros_att_monthly.pay_settled_at IS '调休折钱结算时刻 (首次封账写入; 非空 = 重封账不再折钱, 幂等标记)';
CREATE INDEX idx_hros_att_monthly_archive ON hros_att_monthly (stat_year, stat_month, archive_status);

-- ③ 日结网格列
ALTER TABLE hros_att_daily
    ADD COLUMN leave_minutes    INT NOT NULL DEFAULT 0,
    ADD COLUMN leave_type       SMALLINT,
    ADD COLUMN overtime_minutes INT NOT NULL DEFAULT 0,
    ADD COLUMN trip_minutes     INT NOT NULL DEFAULT 0,
    ADD COLUMN shift_minutes    INT NOT NULL DEFAULT 0;
COMMENT ON COLUMN hros_att_daily.leave_minutes IS '当日请假分钟 (班次派生: 全天/上午/下午 min, 或请假单 ext.hours×60; 非请假日 0)';
COMMENT ON COLUMN hros_att_daily.leave_type IS '当日请假假种快照 (hros_leave_type.code; 非请假日 null; 网格符号「年/事/病/调」)';
COMMENT ON COLUMN hros_att_daily.overtime_minutes IS '当日入账加班分钟 (读 hros_leave_balance_log 加班转入流水 Σminutes; 未入账 0)';
COMMENT ON COLUMN hros_att_daily.trip_minutes IS '当日公差分钟 (出差/外出已批单覆盖日 = 班次全天 min; 否则 0)';
COMMENT ON COLUMN hros_att_daily.shift_minutes IS '当日班次全天分钟快照 (Σ段 − 休息段; 折天分母 A3)';
