package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.SheetTextUtils;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleTemplateRequest;
import com.jc.oa.hros.attendance.dto.AttendanceScheduleTemplateView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.util.AttendanceScheduleImportParser;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 排班导入模板下载: 当前排班制组在册在职且有登录账号的员工姓名/账号 + 当前显示周期
 * (上月21~本月20) 日期列, 班次格留空 (导入语义空白=清空, 模板空列回传前须填好).
 */
@Service
@RequiredArgsConstructor
public class AttendanceScheduleImportTemplateService {

    private final AttendanceQueryService queryService;
    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceScheduleImportValidator importValidator;

    @Transactional(readOnly = true)
    public AttendanceScheduleTemplateView template(AttendanceScheduleTemplateRequest req) {
        AttendanceGroupEntity group = requireGroup(req.groupId());
        importValidator.requireScheduledGroup(group);
        YearMonth label = importValidator.requireCycleMonth(req.month());
        LocalDate[] window = AttendanceScheduleImportParser.cycleWindow(label);
        List<LocalDate> dates = datesOf(window);
        byte[] bytes = SheetTextUtils.write("排班导入模板", headersOf(dates),
                templateRows(group.getId(), dates),
                () -> AttendanceErrorCode.SCHEDULE_IMPORT_INVALID.of("模板生成失败"));
        return new AttendanceScheduleTemplateView(
                "排班导入模板_" + AttendanceScheduleImportParser.monthText(label) + ".xlsx",
                Base64.getEncoder().encodeToString(bytes));
    }

    private AttendanceGroupEntity requireGroup(String raw) {
        AttendanceGroupEntity group = queryService.findGroupOrNull(OrgIdUtils.parseOrNull(raw));
        importValidator.requireScheduledGroup(group);
        return group;
    }

    private static List<LocalDate> datesOf(LocalDate[] window) {
        List<LocalDate> dates = new ArrayList<>();
        for (LocalDate d = window[0]; !d.isAfter(window[1]); d = d.plusDays(1)) {
            dates.add(d);
        }
        return dates;
    }

    private static String[] headersOf(List<LocalDate> dates) {
        String[] headers = new String[2 + dates.size()];
        headers[0] = "姓名";
        headers[1] = "账号";
        for (int i = 0; i < dates.size(); i++) {
            headers[2 + i] = AttendanceScheduleImportParser.headerText(dates.get(i));
        }
        return headers;
    }

    private List<List<String>> templateRows(Long groupId, List<LocalDate> dates) {
        Map<Long, String> usernameByUserId = baseRefMapper.allUsers().stream()
                .collect(Collectors.toMap(AttendanceBaseRefMapper.UserRow::id,
                        AttendanceBaseRefMapper.UserRow::username, (a, b) -> a, LinkedHashMap::new));
        Set<Long> memberIds = queryService.membersOf(groupId).stream()
                .map(m -> m.getEmployeeId()).collect(Collectors.toSet());
        List<List<String>> rows = new ArrayList<>();
        for (AttendanceEmployeeRefMapper.EmployeeRow employee : queryService.allEmployeeRows()) {
            String username = employee.sysUserId() == null ? null
                    : usernameByUserId.get(employee.sysUserId());
            if (!memberIds.contains(employee.employeeId()) || !OaTexts.hasText(username)
                    || employee.workStatus() < AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                    || employee.workStatus() > AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
                continue;
            }
            List<String> row = new ArrayList<>();
            row.add(OaTexts.text(employee.empName()));
            row.add(username);
            dates.forEach(d -> row.add(""));
            rows.add(row);
        }
        return rows;
    }
}