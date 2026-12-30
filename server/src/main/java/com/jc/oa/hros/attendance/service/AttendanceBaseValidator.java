package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.enums.AttendanceAdjustValueEnum;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper.BaseRow;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOrgTreeSupport;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地考勤组纯净归属与参数校验器 (ticket 02, 红线 I-24).
 */
@Component
@RequiredArgsConstructor
public class AttendanceBaseValidator {

    private final AttendanceBaseOrgTreeSupport treeSupport;
    private final AttendanceQueryService queryService;

    /** 校验并返回考勤组保存时的有效 baseId (新建可空; 编辑不可变更已绑基地) */
    public Long validateGroupSave(AttendanceGroupEntity current, Long requestedBaseId,
            Set<Long> departmentIds, Set<Long> employeeIds) {
        Long effectiveBaseId = resolveEffectiveBaseId(current, requestedBaseId);
        if (effectiveBaseId != null) {
            BaseRow base = treeSupport.requireEnabledBase(effectiveBaseId);
            Set<Long> allowedDepts = treeSupport.subtreeOf(base.deptId());
            assertDeptsInSubtree(departmentIds, allowedDepts);
            assertEmployeesInSubtree(employeeIds, allowedDepts);
            return effectiveBaseId;
        }
        Set<Long> enabledBaseDepts = treeSupport.allEnabledBaseSubtreeDepts();
        assertDeptsNotInEnabledBases(departmentIds, enabledBaseDepts);
        assertEmployeesNotInEnabledBases(employeeIds, enabledBaseDepts);
        return null;
    }

    /** 成员增员/同步纯净归属校验 */
    public void validateMemberBind(AttendanceGroupEntity group, Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return;
        }
        if (group.getBaseId() != null) {
            BaseRow base = treeSupport.requireEnabledBase(group.getBaseId());
            assertEmployeesInSubtree(employeeIds, treeSupport.subtreeOf(base.deptId()));
            return;
        }
        assertEmployeesNotInEnabledBases(employeeIds, treeSupport.allEnabledBaseSubtreeDepts());
    }

    public Long resolveEnabledBaseIdByDept(Long deptId) {
        return treeSupport.resolveEnabledBaseIdByDept(deptId);
    }

    /** 校验日级改判值域 */
    public AttendanceAdjustValueEnum validateAdjustDayValue(Integer rawValue) {
        AttendanceAdjustValueEnum value = AttendanceAdjustValueEnum.ofCode(rawValue);
        if (value == null) {
            throw AttendanceErrorCode.ADJUST_DAY_VALUE_INVALID.of(rawValue);
        }
        return value;
    }

    /** 校验并解析必填日期 yyyy-MM-dd */
    public LocalDate parseRequiredDate(String rawDate) {
        LocalDate date = OaTime.parseDate(rawDate);
        if (date == null) {
            throw AttendanceErrorCode.DATE_INVALID.of(OaTexts.text(rawDate));
        }
        return date;
    }

    private static Long resolveEffectiveBaseId(AttendanceGroupEntity current, Long requestedBaseId) {
        if (current == null) {
            return requestedBaseId;
        }
        if (requestedBaseId != null && !requestedBaseId.equals(current.getBaseId())) {
            throw AttendanceErrorCode.GROUP_BASE_IMMUTABLE.of();
        }
        return current.getBaseId();
    }

    private static void assertDeptsInSubtree(Set<Long> departmentIds, Set<Long> allowedDepts) {
        if (departmentIds == null || departmentIds.isEmpty()) {
            return;
        }
        for (Long deptId : departmentIds) {
            if (!allowedDepts.contains(deptId)) {
                throw AttendanceErrorCode.GROUP_BASE_MEMBER_MISMATCH.of("部门#" + deptId);
            }
        }
    }

    private void assertEmployeesInSubtree(Collection<Long> employeeIds, Set<Long> allowedDepts) {
        if (employeeIds == null || employeeIds.isEmpty()) {
            return;
        }
        Map<Long, EmployeeRow> employees = employeeMap();
        List<String> invalid = new ArrayList<>();
        for (Long empId : employeeIds) {
            EmployeeRow row = employees.get(empId);
            if (row != null && (row.departmentId() == null || !allowedDepts.contains(row.departmentId()))) {
                invalid.add(OaTexts.text(row.empName()));
            }
        }
        if (!invalid.isEmpty()) {
            throw AttendanceErrorCode.GROUP_BASE_MEMBER_MISMATCH.of(
                    String.join(AttendanceConstants.NAME_SEPARATOR, invalid));
        }
    }

    private static void assertDeptsNotInEnabledBases(Set<Long> departmentIds, Set<Long> enabledBaseDepts) {
        if (departmentIds == null || departmentIds.isEmpty() || enabledBaseDepts.isEmpty()) {
            return;
        }
        for (Long deptId : departmentIds) {
            if (enabledBaseDepts.contains(deptId)) {
                throw AttendanceErrorCode.HQ_GROUP_BASE_MEMBER_FORBIDDEN.of("部门#" + deptId);
            }
        }
    }

    private void assertEmployeesNotInEnabledBases(Collection<Long> employeeIds, Set<Long> enabledBaseDepts) {
        if (employeeIds == null || employeeIds.isEmpty() || enabledBaseDepts.isEmpty()) {
            return;
        }
        Map<Long, EmployeeRow> employees = employeeMap();
        List<String> forbidden = new ArrayList<>();
        for (Long empId : employeeIds) {
            String name = enabledBaseEmployeeName(empId, employees, enabledBaseDepts);
            if (name != null) {
                forbidden.add(name);
            }
        }
        if (!forbidden.isEmpty()) {
            throw AttendanceErrorCode.HQ_GROUP_BASE_MEMBER_FORBIDDEN.of(
                    String.join(AttendanceConstants.NAME_SEPARATOR, forbidden));
        }
    }

    private static String enabledBaseEmployeeName(Long empId, Map<Long, EmployeeRow> employees,
            Set<Long> enabledBaseDepts) {
        EmployeeRow row = employees.get(empId);
        return (row != null && row.departmentId() != null && enabledBaseDepts.contains(row.departmentId()))
                ? OaTexts.text(row.empName()) : null;
    }

    private Map<Long, EmployeeRow> employeeMap() {
        return queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, r -> r, (a, b) -> a));
    }
}
