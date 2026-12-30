package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.hros.payroll.mapper.PayrollZoneRefMapper.EmployeeDeptRow;
import com.jc.oa.hros.payroll.mapper.PayrollZoneRefMapper.GroupMemberDeptRow;
import com.jc.oa.hros.payroll.service.PayrollZoneService.AttendanceGroupZone;
import com.jc.oa.hros.payroll.service.PayrollZoneService.GroupZoneInfo;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 薪酬区部门子树收集与考勤组判区纯函数支撑 (V463).
 */
public final class PayrollZoneClassificationSupport {

    private PayrollZoneClassificationSupport() {
    }

    public static AttendanceGroupZone classifyEmployeeDepts(Set<Long> employeeIds, List<EmployeeDeptRow> deptRows,
            Set<Long> confDepts, Map<Long, Long> baseByDept) {
        Map<Long, Long> deptByEmp = new LinkedHashMap<>();
        for (EmployeeDeptRow row : deptRows) {
            deptByEmp.put(row.employeeId(), row.departmentId());
        }
        boolean anyConf = false;
        boolean anyNormal = false;
        Set<Long> baseHits = new LinkedHashSet<>();
        for (Long empId : employeeIds) {
            Long deptId = deptByEmp.get(empId);
            if (deptId != null && confDepts.contains(deptId)) {
                anyConf = true;
            } else if (deptId != null && baseByDept.containsKey(deptId)) {
                baseHits.add(baseByDept.get(deptId));
            } else {
                anyNormal = true;
            }
        }
        return mergeMemberZones(anyConf, anyNormal, baseHits);
    }

    public static GroupZoneInfo classifyGroup(Long attBaseId, List<GroupMemberDeptRow> rows,
            Set<Long> confDepts, Map<Long, Long> baseByDept, Set<Long> enabledBases) {
        if (attBaseId != null) {
            return classifyBaseGroup(attBaseId, rows, confDepts, baseByDept, enabledBases);
        }
        return classifyHqGroup(rows, confDepts, baseByDept);
    }

    private static GroupZoneInfo classifyHqGroup(List<GroupMemberDeptRow> rows,
            Set<Long> confDepts, Map<Long, Long> baseByDept) {
        if (rows == null || rows.isEmpty()) {
            return GroupZoneInfo.NORMAL_INFO;
        }
        if (rows.stream().anyMatch(r -> r.departmentId() != null && baseByDept.containsKey(r.departmentId()))) {
            return GroupZoneInfo.MIXED_INFO;
        }
        boolean anyConf = rows.stream().anyMatch(r -> r.departmentId() != null && confDepts.contains(r.departmentId()));
        boolean anyNormal = rows.stream().anyMatch(r -> r.departmentId() == null || !confDepts.contains(r.departmentId()));
        if (anyConf && anyNormal) {
            return GroupZoneInfo.MIXED_INFO;
        }
        return anyConf ? GroupZoneInfo.CONFIDENTIAL_INFO : GroupZoneInfo.NORMAL_INFO;
    }

    private static GroupZoneInfo classifyBaseGroup(long attBaseId, List<GroupMemberDeptRow> rows,
            Set<Long> confDepts, Map<Long, Long> baseByDept, Set<Long> enabledBases) {
        if (!enabledBases.contains(attBaseId)) {
            return GroupZoneInfo.MIXED_INFO;
        }
        if (rows != null) {
            for (GroupMemberDeptRow row : rows) {
                Long deptId = row.departmentId();
                boolean inConf = deptId != null && confDepts.contains(deptId);
                Long resolvedBase = deptId == null ? null : baseByDept.get(deptId);
                if (inConf || !Long.valueOf(attBaseId).equals(resolvedBase)) {
                    return GroupZoneInfo.MIXED_INFO;
                }
            }
        }
        return new GroupZoneInfo(AttendanceGroupZone.BASE, attBaseId);
    }

    private static AttendanceGroupZone mergeMemberZones(boolean anyConf, boolean anyNormal, Set<Long> baseHits) {
        int buckets = (anyConf ? 1 : 0) + (anyNormal ? 1 : 0) + (baseHits.isEmpty() ? 0 : 1);
        if (buckets > 1 || baseHits.size() > 1) {
            return AttendanceGroupZone.MIXED;
        }
        if (anyConf) {
            return AttendanceGroupZone.CONFIDENTIAL;
        }
        return baseHits.isEmpty() ? AttendanceGroupZone.NORMAL : AttendanceGroupZone.BASE;
    }

    public static Set<Long> collectSubtree(long rootId, Map<Long, List<Long>> children) {
        Set<Long> visited = new LinkedHashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long id = queue.poll();
            if (visited.add(id)) {
                queue.addAll(children.getOrDefault(id, List.of()));
            }
        }
        return visited;
    }
}
