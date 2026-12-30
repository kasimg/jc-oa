-- =====================================================================
-- V200__hros_leave_type_min_minutes.sql — 假种最小单位 (工资考勤全链刀② B2/G2)
--   hros_leave_type.min_minutes: 申请下限兼步长 (申请时长 min 须为其整数倍), 0 = 不限; 默认 30。
--   校验点在 approval 域发起口 (ApprovalAttendanceRuleValidator): 建单经 ApprovalDurationUtils 算出
--   时长后挡回, 提交即拒不静默取整 (APR-1104)。unit=天 的额度种 (年假) 走上午/下午档, 不受此校验。
--   口径来源: 总计划 §1 第五轮拍板 11「请假下限落假种字典」+ 11-01 拍板 18「调休半小时起、半小时递增」。
--   管理面 = 现有「请假管理」树假种编辑 (AttendanceLeaveTypeSaveRequest.minMinutes)。
-- =====================================================================

ALTER TABLE hros_leave_type
    ADD COLUMN min_minutes INT NOT NULL DEFAULT 30 CHECK (min_minutes >= 0 AND min_minutes <= 1440);
COMMENT ON COLUMN hros_leave_type.min_minutes IS '最小申请单位分钟 (下限兼步长, 申请时长须为整数倍; 0=不限; 默认 30; unit=天 额度种走半天档不受此校验)';
