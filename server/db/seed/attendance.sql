-- =====================================================================
-- db/seed/attendance.sql — 考勤/假期演示数据 (2026-11-06 e2e 业务闭环刀)
--
-- 定位: hros 考勤域的演示态单源 —— 迁移只建表与流程/组织种子 (V109 演示考勤组
-- 挂张三/李四, V210 请假流程定义), 演示假期余额走本文件; reset-dev 重放后,
-- e2e 案例的期望值以此为锚 (写死口径)。
--
-- 余额派生口径 (三份镜像同真值: ApprovalAttendanceRefMapper.balanceDaysOf /
-- AttendanceLeaveBalanceQueryService.toView / AttendanceBalanceLedgerSupport.balanceAfter):
--   剩余 = 额度行 granted_days_new (兜 granted_days) + 最近一笔清零 (change_type 4/7) 后 Σ流水 days
-- 因此「发放」只落额度行, 留痕流水 days 恒 0 不参与派生 (照 UI 手动调整同构);
-- 流水里写 days=5 会与额度行双计 = 余额变 10 天。
--
-- 幂等: 额度行走 partial unique ON CONFLICT upsert; 流水表 append-only
-- (check-standards 拦 *_log 的 UPDATE/DELETE), 以 remark 锚 WHERE NOT EXISTS
-- 防重放翻倍。覆盖对象 = 迁移造的演示员工 (V109: 张三 SEED-P001 / 李四
-- SEED-P002, 桥 seed_apr01/seed_apr02), 不触其它运行期数据。
-- =====================================================================

-- ① 年假额度: 各 5 天 (2026 年度)。两人均当年入职, 年假自动配给按规则不配
--    (首配特例), 演示余额只能这里给; 有流水即跳的配给幂等位不受影响。
INSERT INTO hros_leave_balance (employee_id, leave_type, stat_year, granted_days, granted_days_new, remark)
SELECT e.id, 5, 2026, 0, 5.0, 'e2e 演示: 年假配给 5 天'
  FROM hros_employee e
 WHERE e.emp_no IN ('SEED-P001', 'SEED-P002') AND e.deleted = FALSE
ON CONFLICT (employee_id, leave_type, stat_year) WHERE deleted = FALSE DO UPDATE
    SET granted_days = 0, granted_days_new = EXCLUDED.granted_days_new,
        remark = EXCLUDED.remark, deleted = FALSE;

-- ② 发放留痕 (change_type=1, days 恒 0 不参与派生; remark 锚防重放)
INSERT INTO hros_leave_balance_log (employee_id, leave_type, stat_year, change_type, days, balance_after, remark)
SELECT b.employee_id, b.leave_type, b.stat_year, 1, 0.0, 5.0, 'e2e 演示: 年假配给 5 天'
  FROM hros_leave_balance b
 WHERE b.stat_year = 2026 AND b.leave_type = 5 AND b.deleted = FALSE
   AND b.employee_id IN (SELECT id FROM hros_employee
                          WHERE emp_no IN ('SEED-P001', 'SEED-P002') AND deleted = FALSE)
   AND NOT EXISTS (SELECT 1 FROM hros_leave_balance_log l
                    WHERE l.employee_id = b.employee_id AND l.leave_type = b.leave_type
                      AND l.stat_year = b.stat_year AND l.change_type = 1
                      AND l.remark = 'e2e 演示: 年假配给 5 天' AND l.deleted = FALSE);
