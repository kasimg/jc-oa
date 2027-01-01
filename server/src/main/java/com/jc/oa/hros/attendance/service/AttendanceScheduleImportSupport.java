package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.AttendanceScheduleConstants;
import com.jc.oa.hros.attendance.dto.AttendanceGroupOptionView;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleImportErrorView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.enums.AttendanceGroupTypeEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceShiftMapper;
import com.jc.oa.hros.attendance.util.AttendanceScheduleImportParser;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 排班 Excel 矩阵导入解析/校验单源 (Web 导入与 AI 对外导入共用):
 * 文件级闸 + 表头解析 + 逐行/逐格校验, 产出待写操作集与错误清单; 零写库.
 * 真正写库由 AttendanceScheduleImportWriteService 在后续事务中执行.
 */
@Component
@RequiredArgsConstructor
public class AttendanceScheduleImportSupport {

    public record CellOp(long employeeId, LocalDate date, Long shiftId) {
    }

    public record Plan(long groupId, String groupName, List<CellOp> ops,
            List<AttendanceScheduleImportErrorView> errors) {
        public int plannedFilled() {
            return (int) ops.stream().filter(op -> op.shiftId() != null).count();
        }

        public int plannedCleared() {
            return (int) ops.stream().filter(op -> op.shiftId() == null).count();
        }
    }

    private record DateCol(int index, LocalDate date) {
    }

    private record Header(int rowIndex, List<DateCol> cols, int nameCol, int accountCol) {
    }

    private static final class Lookup {
        private final Map<String, AttendanceEmployeeRefMapper.EmployeeRow> byUsername;
        private final Set<Long> memberIds;
        private final Map<String, AttendanceShiftEntity> shifts;

        private Lookup(Map<String, AttendanceEmployeeRefMapper.EmployeeRow> byUsername,
                Set<Long> memberIds, Map<String, AttendanceShiftEntity> shifts) {
            this.byUsername = byUsername;
            this.memberIds = memberIds;
            this.shifts = shifts;
        }
    }

    private record ParseOutcome(List<CellOp> ops, List<AttendanceScheduleImportErrorView> errors) {
    }

    private static final class RestHolder {
        private AttendanceShiftEntity shift;
    }

    private final AttendanceQueryService queryService;
    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceShiftMapper shiftMapper;
    private final AttendanceScheduleImportValidator importValidator;
    private final AttendanceScheduleWriteValidator writeValidator;
    private final AttendanceOptionsQueryService optionsQueryService;

    /** 解析 + 全量校验: 文件级非法抛 ATT 错误码; 行/格错误收 errors; 不写任何库 */
    public Plan plan(String groupIdRaw, String monthRaw, String fileName, long size, byte[] bytes) {
        AttendanceGroupEntity group = requireGroup(groupIdRaw);
        YearMonth label = importValidator.requireCycleMonth(monthRaw);
        LocalDate[] window = AttendanceScheduleImportParser.cycleWindow(label);
        writeValidator.requirePeriodOpen(group, window[0], window[1]);
        importValidator.requireFile(fileName, size);
        List<List<String>> rows = readRows(bytes);
        Header header = parseHeader(rows, label, window);
        ParseOutcome outcome = collectOps(rows, header, lookupOf(group.getId()));
        return new Plan(group.getId(), OaTexts.text(group.getName()), outcome.ops(),
                outcome.errors());
    }

    private ParseOutcome collectOps(List<List<String>> rows, Header header, Lookup lookup) {
        List<AttendanceScheduleImportErrorView> errors = new ArrayList<>();
        List<CellOp> ops = new ArrayList<>();
        Set<Long> seenEmployees = new LinkedHashSet<>();
        RestHolder restHolder = new RestHolder();
        for (int r = header.rowIndex() + 1; r < rows.size(); r++) {
            List<String> row = rows.get(r);
            String name = SheetTextUtils.value(row, header.nameCol());
            String account = SheetTextUtils.value(row, header.accountCol());
            if (!OaTexts.hasText(name) && !OaTexts.hasText(account)) {
                continue;
            }
            int excelRow = r + 1;
            AttendanceEmployeeRefMapper.EmployeeRow employee = resolveEmployee(
                    excelRow, name, account, lookup, errors);
            if (employee == null) {
                continue;
            }
            if (!seenEmployees.add(employee.employeeId())) {
                errors.add(new AttendanceScheduleImportErrorView(excelRow, name, "",
                        "员工账号在文件中重复出现"));
                continue;
            }
            collectRowCells(row, excelRow, name, employee, header, lookup.shifts, restHolder,
                    ops, errors);
        }
        return new ParseOutcome(ops, errors);
    }

    private void collectRowCells(List<String> row, int excelRow, String name,
            AttendanceEmployeeRefMapper.EmployeeRow employee, Header header,
            Map<String, AttendanceShiftEntity> shifts, RestHolder restHolder,
            List<CellOp> ops, List<AttendanceScheduleImportErrorView> errors) {
        for (DateCol col : header.cols()) {
            String cell = SheetTextUtils.value(row, col.index());
            if (!OaTexts.hasText(cell)) {
                ops.add(new CellOp(employee.employeeId(), col.date(), null));
                continue;
            }
            if (AttendanceScheduleConstants.REST_NAMES.contains(cell)) {
                if (restHolder.shift == null) {
                    restHolder.shift = writeValidator.requireImportRestShift();
                }
                ops.add(new CellOp(employee.employeeId(), col.date(), restHolder.shift.getId()));
                continue;
            }
            AttendanceShiftEntity shift = shifts.get(cell);
            if (shift == null) {
                errors.add(new AttendanceScheduleImportErrorView(excelRow, name,
                        col.date().toString(), "班次「" + cell + "」不存在"));
                continue;
            }
            ops.add(new CellOp(employee.employeeId(), col.date(), shift.getId()));
        }
    }

    private Lookup lookupOf(Long groupId) {
        Map<Long, String> usernameByUserId = baseRefMapper.allUsers().stream()
                .collect(Collectors.toMap(AttendanceBaseRefMapper.UserRow::id,
                        AttendanceBaseRefMapper.UserRow::username, (a, b) -> a, LinkedHashMap::new));
        Map<String, AttendanceEmployeeRefMapper.EmployeeRow> byUsername = new LinkedHashMap<>();
        for (AttendanceEmployeeRefMapper.EmployeeRow row : queryService.allEmployeeRows()) {
            String username = row.sysUserId() == null ? null : usernameByUserId.get(row.sysUserId());
            if (OaTexts.hasText(username)) {
                byUsername.put(username, row);
            }
        }
        Set<Long> memberIds = queryService.membersOf(groupId).stream()
                .map(AttendanceGroupMemberEntity::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
        Map<String, AttendanceShiftEntity> shifts = new LinkedHashMap<>();
        for (AttendanceShiftEntity shift : shiftMapper.selectList(
                Wrappers.<AttendanceShiftEntity>lambdaQuery())) {
            shifts.put(OaTexts.trim(OaTexts.text(shift.getName())), shift);
        }
        return new Lookup(byUsername, memberIds, shifts);
    }

    private AttendanceEmployeeRefMapper.EmployeeRow resolveEmployee(int excelRow, String name,
            String account, Lookup lookup, List<AttendanceScheduleImportErrorView> errors) {
        if (!OaTexts.hasText(name) || !OaTexts.hasText(account)) {
            errors.add(new AttendanceScheduleImportErrorView(excelRow, name, "", "姓名或账号缺失"));
            return null;
        }
        AttendanceEmployeeRefMapper.EmployeeRow employee = lookup.byUsername.get(account);
        if (employee == null) {
            errors.add(new AttendanceScheduleImportErrorView(excelRow, name, "", "账号不存在"));
            return null;
        }
        if (!OaTexts.text(employee.empName()).equals(name)) {
            errors.add(new AttendanceScheduleImportErrorView(excelRow, name, "", "姓名与账号不一致"));
            return null;
        }
        if (!lookup.memberIds.contains(employee.employeeId())) {
            errors.add(new AttendanceScheduleImportErrorView(excelRow, name, "", "员工不属于当前考勤组"));
            return null;
        }
        if (employee.workStatus() < AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                || employee.workStatus() > AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
            errors.add(new AttendanceScheduleImportErrorView(excelRow, name, "", "员工非在职"));
            return null;
        }
        return employee;
    }

    /** groupId 空 = 默认唯一启用的排班制考勤组; 多个/无则报错要求显式传 groupId */
    private AttendanceGroupEntity requireGroup(String raw) {
        Long id = OrgIdUtils.parseOrNull(raw);
        if (!OaTexts.hasText(raw)) {
            id = defaultScheduledGroupId();
        }
        AttendanceGroupEntity group = queryService.findGroupOrNull(id);
        importValidator.requireScheduledGroup(group);
        return group;
    }

    private Long defaultScheduledGroupId() {
        List<AttendanceGroupOptionView> scheduled = optionsQueryService.groupOptions().stream()
                .filter(g -> Integer.valueOf(AttendanceGroupTypeEnum.SCHEDULED.code())
                        .equals(g.attendanceType()) && Boolean.TRUE.equals(g.enabled()))
                .toList();
        if (scheduled.size() != 1) {
            throw AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of(scheduled.isEmpty()
                    ? "未找到启用的排班制考勤组，请传 groupId"
                    : "存在多个排班制考勤组，请传 groupId 指定");
        }
        return scheduled.get(0).id();
    }

    private List<List<String>> readRows(byte[] bytes) {
        return SheetTextUtils.read(bytes == null ? new byte[0] : bytes,
                () -> AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("Excel 文件无法解析"));
    }

    private Header parseHeader(List<List<String>> rows, YearMonth label, LocalDate[] window) {
        for (int r = 0; r < rows.size(); r++) {
            List<DateCol> cols = dateCols(rows.get(r), label, window);
            if (cols.isEmpty()) {
                continue;
            }
            int firstDateCol = cols.get(0).index();
            importValidator.requireHeaderPosition(firstDateCol);
            cols.sort(Comparator.comparingInt(DateCol::index));
            return new Header(r, cols, firstDateCol - 2, firstDateCol - 1);
        }
        importValidator.requireHeaderFound();
        return null;
    }

    private List<DateCol> dateCols(List<String> row, YearMonth label, LocalDate[] window) {
        List<DateCol> cols = new ArrayList<>();
        Set<LocalDate> seenDates = new LinkedHashSet<>();
        for (int c = 0; c < row.size(); c++) {
            LocalDate date = AttendanceScheduleImportParser.parseHeaderDate(row.get(c), label);
            if (date == null) {
                continue;
            }
            importValidator.requireHeaderDateInWindow(row.get(c), date, window);
            importValidator.requireHeaderDateUnique(row.get(c), seenDates.add(date));
            cols.add(new DateCol(c, date));
        }
        return cols;
    }
}