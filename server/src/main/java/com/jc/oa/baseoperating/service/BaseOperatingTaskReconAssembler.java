package com.jc.oa.baseoperating.service;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper.DeptRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskReconRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskReconRefMapper.AttAdjustRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskReconRefMapper.AttDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskReconRefMapper.AttGroupMemberRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskReconRefMapper.AttScheduleRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.OperatingTaskRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskDailyRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingTaskRefMapper.TaskMemberRow;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpReconDayCellView;
import com.jc.oa.baseoperating.mapping.BaseOperatingTaskMapping.OpReconMemberView;
import com.jc.oa.common.base.OaTexts;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 考勤与基地日报并排核对组装器（无门禁对照 + 突出异常行）。
 */
@Component
@RequiredArgsConstructor
public class BaseOperatingTaskReconAssembler {

    private record Discrepancy(String type, String text, boolean highlight) {
    }

    static final class AttendanceSnapshot {
        final Map<Long, Map<LocalDate, AttDailyRow>> dailyByEmpDate = new LinkedHashMap<>();
        final Map<Long, Map<LocalDate, AttAdjustRow>> adjustByEmpDate = new LinkedHashMap<>();
        final Map<Long, Map<LocalDate, AttScheduleRow>> scheduleByEmpDate = new LinkedHashMap<>();
        final Map<Long, BigDecimal> attendDaysByEmp = new LinkedHashMap<>();
        final Map<Long, AttGroupMemberRow> groupByEmp = new LinkedHashMap<>();
        final Set<Long> sealedGroupIds = new HashSet<>();
    }

    private final BaseAccessScopeService accessScope;
    private final BaseOperatingTaskRefMapper taskRefMapper;
    private final BaseOperatingTaskReconRefMapper reconRefMapper;

    /** 构建并排核对全量成员视图 */
    public List<OpReconMemberView> buildReconMembers(
            OperatingTaskRow task, List<TaskMemberRow> allMembers, List<TaskDailyRow> dailies,
            Map<Long, Map<LocalDate, BigDecimal>> qtyByEmpDate, YearMonth ym, LocalDate today,
            boolean settled, Map<Long, EmpRow> empById, Map<Long, DeptRow> deptById) {
        LocalDate from = ym.atDay(1);
        LocalDate to = ym.atEndOfMonth();
        Map<Long, TaskMemberRow> targets = collectTargetMembers(
                task.id(), allMembers, dailies, qtyByEmpDate, from, to);
        AttendanceSnapshot att = loadAttendanceSnapshot(ym, from, to);
        Map<String, Long> editCounts = loadEditCounts(task.id(), from, to);

        List<OpReconMemberView> views = new ArrayList<>();
        for (TaskMemberRow member : targets.values()) {
            views.add(buildReconMemberView(
                    task, member, ym, today, settled,
                    qtyByEmpDate.getOrDefault(member.empId(), Map.of()),
                    att, editCounts, empById, deptById));
        }
        return views;
    }

    private Map<Long, TaskMemberRow> collectTargetMembers(long taskId, List<TaskMemberRow> allMembers,
            List<TaskDailyRow> dailies, Map<Long, Map<LocalDate, BigDecimal>> qtyByEmpDate,
            LocalDate from, LocalDate to) {
        Map<Long, TaskMemberRow> targets = new LinkedHashMap<>();
        for (TaskMemberRow m : allMembers) {
            boolean inMonth = (m.joinDate() == null || !m.joinDate().isAfter(to))
                    && (m.quitDate() == null || !m.quitDate().isBefore(from));
            if (inMonth || qtyByEmpDate.containsKey(m.empId())) {
                targets.put(m.empId(), m);
            }
        }
        for (TaskDailyRow d : dailies) {
            targets.putIfAbsent(d.empId(), new TaskMemberRow(0L, taskId, d.empId(), d.empName(), from, to));
        }
        return targets;
    }

    private OpReconMemberView buildReconMemberView(
            OperatingTaskRow task, TaskMemberRow member, YearMonth ym, LocalDate today, boolean settled,
            Map<LocalDate, BigDecimal> dailyMap, AttendanceSnapshot att, Map<String, Long> editCounts,
            Map<Long, EmpRow> empById, Map<Long, DeptRow> deptById) {
        long empId = member.empId();
        EmpRow emp = empById.get(empId);
        boolean external = isExternalSupport(emp, task.baseId());
        String deptName = resolveDeptName(emp, deptById);
        AttGroupMemberRow gm = att.groupByEmp.get(empId);
        boolean attLocked = gm != null && att.sealedGroupIds.contains(gm.groupId());

        List<OpReconDayCellView> cells = new ArrayList<>();
        int filledDays = 0;
        BigDecimal empTotal = BigDecimal.ZERO;
        boolean hasDiscrepancy = false;
        for (int day = 1; day <= ym.lengthOfMonth(); day++) {
            LocalDate date = ym.atDay(day);
            BigDecimal qty = dailyMap.get(date);
            if (qty != null) {
                filledDays++;
                empTotal = empTotal.add(qty);
            }
            OpReconDayCellView cell = buildDayCell(empId, date, qty, settled, today, member, att, editCounts);
            hasDiscrepancy = hasDiscrepancy || cell.highlight();
            cells.add(cell);
        }
        return toMemberView(member, deptName, external, gm, attLocked, filledDays, empTotal,
                att.attendDaysByEmp.get(empId), hasDiscrepancy, cells);
    }

    private OpReconDayCellView buildDayCell(long empId, LocalDate date, BigDecimal qty, boolean settled,
            LocalDate today, TaskMemberRow member, AttendanceSnapshot att, Map<String, Long> editCounts) {
        AttDailyRow attDaily = att.dailyByEmpDate.getOrDefault(empId, Map.of()).get(date);
        AttAdjustRow attAdjust = att.adjustByEmpDate.getOrDefault(empId, Map.of()).get(date);
        AttScheduleRow attSched = att.scheduleByEmpDate.getOrDefault(empId, Map.of()).get(date);
        long editCount = editCounts.getOrDefault(empId + "|" + date, 0L);

        Discrepancy disc = evaluateDiscrepancy(qty, attDaily, attAdjust, date, today, member);
        Integer attStatus = attDaily == null ? null : attDaily.status();
        Integer adjVal = attAdjust == null ? null : attAdjust.adjustValue();
        return new OpReconDayCellView(
                date.toString(), qty, settled, editCount,
                attStatus, attStatus == null ? "未日结" : attStatusText(attStatus),
                adjVal, adjVal == null ? "" : adjustValueText(adjVal),
                attSched == null ? null : attSched.shiftId(),
                attSched == null ? "" : OaTexts.text(attSched.shiftName()),
                attDaily == null, disc.type, disc.text, disc.highlight);
    }

    private static OpReconMemberView toMemberView(TaskMemberRow member, String deptName, boolean external,
            AttGroupMemberRow gm, boolean attLocked, int filledDays, BigDecimal empTotal,
            BigDecimal attendDays, boolean hasDiscrepancy, List<OpReconDayCellView> cells) {
        return new OpReconMemberView(
                member.empId(), OaTexts.text(member.empName()), deptName,
                external, external ? BaseOperatingConstants.EXTERNAL_SUPPORT_WARNING : "",
                member.quitDate() == null,
                gm == null ? null : gm.groupId(),
                gm == null ? "" : OaTexts.text(gm.groupName()),
                gm == null ? null : gm.attendanceType(),
                attLocked, filledDays, empTotal, attendDays, hasDiscrepancy, cells);
    }

    private boolean isExternalSupport(EmpRow emp, long baseId) {
        Long ownBaseId = emp == null ? null : accessScope.resolveOwnBaseIdByDept(emp.departmentId());
        return !Objects.equals(ownBaseId, baseId);
    }

    private static String resolveDeptName(EmpRow emp, Map<Long, DeptRow> deptById) {
        if (emp == null || emp.departmentId() == null) {
            return "";
        }
        DeptRow dept = deptById.get(emp.departmentId());
        return dept == null ? "" : OaTexts.text(dept.name());
    }

    private static Discrepancy evaluateDiscrepancy(BigDecimal qty, AttDailyRow attDaily,
            AttAdjustRow attAdjust, LocalDate date, LocalDate today, TaskMemberRow member) {
        Integer adj = attAdjust == null ? null : attAdjust.adjustValue();
        boolean adjustedNormal = adj != null && adj >= 1 && adj <= 3;
        Integer st = attDaily == null ? null : attDaily.status();
        if (qty != null && qty.signum() > 0) {
            return evalPositiveQtyDiscrepancy(st, adj, adjustedNormal);
        }
        if (isInServiceOnDate(date, today, member) && (adjustedNormal || Integer.valueOf(1).equals(st))) {
            return new Discrepancy("ATTEND_NO_QTY", "正常出勤但未报产量", true);
        }
        return new Discrepancy("NONE", "", false);
    }

    private static Discrepancy evalPositiveQtyDiscrepancy(Integer st, Integer adj, boolean adjustedNormal) {
        if (adjustedNormal) {
            return new Discrepancy("NONE", "", false);
        }
        if (st == null || st == 5 || st == 6 || Integer.valueOf(4).equals(adj)) {
            return new Discrepancy("QTY_ON_NON_ATTEND", "有产量但未出勤/未日结", true);
        }
        if (st >= 2 && st <= 4) {
            return new Discrepancy("QTY_WITH_CARD_ISSUE", "有产量但考勤异常(" + attStatusText(st) + ")", true);
        }
        return new Discrepancy("NONE", "", false);
    }

    private static boolean isInServiceOnDate(LocalDate date, LocalDate today, TaskMemberRow member) {
        return !date.isAfter(today)
                && (member.joinDate() == null || !date.isBefore(member.joinDate()))
                && (member.quitDate() == null || !date.isAfter(member.quitDate()));
    }

    private AttendanceSnapshot loadAttendanceSnapshot(YearMonth ym, LocalDate from, LocalDate to) {
        AttendanceSnapshot snap = new AttendanceSnapshot();
        for (AttDailyRow r : reconRefMapper.attDailyRows(from, to)) {
            snap.dailyByEmpDate.computeIfAbsent(r.employeeId(), k -> new LinkedHashMap<>()).put(r.workDate(), r);
        }
        for (AttAdjustRow r : reconRefMapper.attAdjustRows(from, to)) {
            snap.adjustByEmpDate.computeIfAbsent(r.employeeId(), k -> new LinkedHashMap<>()).putIfAbsent(r.workDate(), r);
        }
        for (AttScheduleRow r : reconRefMapper.attScheduleRows(from, to)) {
            snap.scheduleByEmpDate.computeIfAbsent(r.employeeId(), k -> new LinkedHashMap<>()).put(r.workDate(), r);
        }
        for (var r : reconRefMapper.attMonthlyRows(ym.getYear(), ym.getMonthValue())) {
            snap.attendDaysByEmp.put(r.employeeId(), r.attendDays());
        }
        for (AttGroupMemberRow gm : reconRefMapper.attGroupMembers()) {
            snap.groupByEmp.putIfAbsent(gm.employeeId(), gm);
        }
        snap.sealedGroupIds.addAll(reconRefMapper.attSealedGroupIds(ym.getYear(), ym.getMonthValue()));
        return snap;
    }

    private Map<String, Long> loadEditCounts(long taskId, LocalDate from, LocalDate to) {
        Map<String, Long> map = new LinkedHashMap<>();
        for (var r : taskRefMapper.taskDailyEditLogKeys(taskId, from, to)) {
            map.merge(r.empId() + "|" + r.reportDate(), 1L, Long::sum);
        }
        return map;
    }

    private static String attStatusText(int code) {
        return switch (code) {
            case 1 -> "正常";
            case 2 -> "迟到";
            case 3 -> "早退";
            case 4 -> "缺卡";
            case 5 -> "旷工";
            case 6 -> "请假";
            default -> "未日结";
        };
    }

    private static String adjustValueText(int code) {
        return switch (code) {
            case 1 -> "出差";
            case 2 -> "外出";
            case 3 -> "免计正常";
            case 4 -> "缺勤";
            default -> "";
        };
    }
}
