package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupOptionView;
import com.jc.oa.hros.attendance.dto.AttendanceMemberView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.AttendanceCalendarService;
import com.jc.oa.hros.attendance.service.AttendanceQueryService;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport.BaseNameIndex;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport.SealedKeyIndex;
import java.time.YearMonth;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地考勤范围与组详情组装支撑 (ticket 02): 收拢组候选、详情及矩阵/月报历史封账圈定逻辑, 保持门面精简.
 */
@Component
@RequiredArgsConstructor
public class AttendanceBaseOperatingScopeSupport {

    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceCalendarService calendarService;
    private final AttendanceBaseOperatingSupport support;

    public List<AttendanceGroupOptionView> groupOptions(long baseId) {
        Map<Long, Long> counts = memberMapper.countByGroup().stream().collect(
                Collectors.toMap(AttendanceGroupMemberMapper.GroupCountRow::groupId,
                        AttendanceGroupMemberMapper.GroupCountRow::cnt, (a, b) -> a));
        return support.groupsOfBase(baseId).stream()
                .map(g -> AttendanceMapping.groupOptionView(g, counts.getOrDefault(g.getId(), 0L)))
                .toList();
    }

    public AttendanceGroupDetailView groupDetail(long groupId) {
        AttendanceGroupEntity group = AttendanceErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
        BaseNameIndex names = support.nameIndex();
        List<AttendanceMemberView> members = queryService.membersOf(group.getId()).stream()
                .map(m -> AttendanceMapping.member(m.getEmployeeId(), names.employee(m.getEmployeeId())))
                .toList();
        return new AttendanceGroupDetailView(
                AttendanceMapping.groupView(group, members.size(), calendarService.shiftById(group.getShiftId())),
                members);
    }

    public Set<Long> baseCurrentMemberIds(long baseId, Long groupId) {
        if (groupId != null) {
            return new LinkedHashSet<>(memberMapper.employeeIdsOfGroup(groupId));
        }
        return support.groupBindingIndex(baseId).employeeIds();
    }

    public Set<Long> resolveMatrixTargets(long baseId, YearMonth ym, Long groupId,
            Map<Long, Long> groupByEmp, Set<Long> locked) {
        Set<Long> out = new LinkedHashSet<>();
        if (groupId != null) {
            AttendanceGroupMonthEntity gm = support.findGroupMonth(groupId, ym.getYear(), ym.getMonthValue());
            if (gm != null && Boolean.TRUE.equals(gm.getSealed())) {
                addSealedGroupMembers(gm, groupId, groupByEmp, locked, out);
                return out;
            }
            out.addAll(memberMapper.employeeIdsOfGroup(groupId));
            return out;
        }
        for (AttendanceGroupMonthEntity gm : support.sealedGroupMonthsOfBase(
                baseId, ym.getYear(), ym.getMonthValue())) {
            addSealedGroupMembers(gm, gm.getGroupId(), groupByEmp, locked, out);
        }
        out.addAll(support.groupBindingIndex(baseId).employeeIds());
        return out;
    }

    public Set<Long> resolveMonthlyScope(long baseId, Integer y, Integer m, Long groupId,
            SealedKeyIndex sealedIndex) {
        Set<Long> out = new LinkedHashSet<>();
        if (groupId != null && y != null && m != null) {
            AttendanceGroupMonthEntity gm = support.findGroupMonth(groupId, y, m);
            if (gm != null && Boolean.TRUE.equals(gm.getSealed())) {
                for (Long empId : support.snapshotMemberIds(gm.getId())) {
                    sealedIndex.put(empId, y, m, gm);
                    out.add(empId);
                }
                return out;
            }
            out.addAll(memberMapper.employeeIdsOfGroup(groupId));
            return out;
        }
        out.addAll(sealedIndex.employeeIds());
        out.addAll(baseCurrentMemberIds(baseId, groupId));
        return out;
    }

    private void addSealedGroupMembers(AttendanceGroupMonthEntity gm, Long groupId,
            Map<Long, Long> groupByEmp, Set<Long> locked, Set<Long> out) {
        for (Long empId : support.snapshotMemberIds(gm.getId())) {
            groupByEmp.put(empId, groupId);
            locked.add(empId);
            out.add(empId);
        }
    }
}
