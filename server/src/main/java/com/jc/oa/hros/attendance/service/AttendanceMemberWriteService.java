package com.jc.oa.hros.attendance.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceGroupDetailView;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindRequest;
import com.jc.oa.hros.attendance.dto.AttendanceMemberBindResult;
import com.jc.oa.hros.attendance.dto.AttendanceMemberSkipView;
import com.jc.oa.hros.attendance.dto.AttendanceMemberUnbindRequest;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.factory.AttendanceFactory;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤组成员写服务: 细粒度 bind/unbind + 保存物化共用的成员差集单源。
 * 口径 (差异③见 AttendanceErrorCode 类注释):
 * ① 换组必须先从原组显式摘除 (ATT-1011), 不做「后占者赢」抢占;
 * ② bind 已在组内幂等跳过 (重复不报错也不刷留痕, 注释登记 —— 原站选人组件无此可比口径);
 * ③ unbind 任一员工不在本组整次拒绝 (ATT-1012, 入口防御, 半摘不幂等);
 * ④ bind/unbind 不改组 scope 快照列 —— scope 仅 group/save 维护, 成员真值单源 member 表。
 */
@Service
@RequiredArgsConstructor
public class AttendanceMemberWriteService {

    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceQueryService queryService;
    private final AttendanceFactory factory;
    private final AttendancePayrollGuardValidator payrollGuard;
    private final AttendanceMemberZoneGuard zoneGuard;
    private final AttendanceBaseValidator baseValidator;

    /** 挂组: 存在性/纯净基地归属/他组冲突闸 → 本组已有跳过 → 其余插行; skipBound=true 改跳过他组成员
     * 并回执未挂名单 (部门批量口径); 回显组详情+未挂名单 */
    @Transactional
    public AttendanceMemberBindResult bind(AttendanceMemberBindRequest req) {
        AttendanceGroupEntity group = requireGroupEntity(OrgIdUtils.parseOrNull(req.groupId()));
        Set<Long> employeeIds = factory.idSet(req.employeeIds());
        baseValidator.validateMemberBind(group, employeeIds);
        List<AttendanceMemberSkipView> skipped = Boolean.TRUE.equals(req.skipBound())
                ? bindSkipping(group.getId(), employeeIds)
                : bindStrict(group.getId(), employeeIds);
        return new AttendanceMemberBindResult(queryService.groupDetail(group.getId()), skipped);
    }

    /** 严格口径 (默认): 他组冲突整批拒 ATT-1011, 语义不变 */
    private List<AttendanceMemberSkipView> bindStrict(Long groupId, Set<Long> employeeIds) {
        assertBindable(employeeIds, groupId);
        insertMissing(groupId, employeeIds);
        return List.of();
    }

    /** 跳过口径 (skipBound=true): 他组成员跳过进回执; 员工不存在/非在职仍拒 (数据错误非冲突) */
    private List<AttendanceMemberSkipView> bindSkipping(Long groupId, Set<Long> employeeIds) {
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = employeeRows();
        Set<Long> existing = employeeIdsOf(groupId);
        Set<Long> additions = new LinkedHashSet<>();
        List<AttendanceMemberSkipView> skipped = new ArrayList<>();
        for (Long employeeId : employeeIds) {
            AttendanceEmployeeRefMapper.EmployeeRow row = employees.get(employeeId);
            if (row == null) {
                throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of(employeeId);
            }
            assertOnDuty(row);
            AttendanceGroupMemberEntity bound = queryService.memberOfEmployee(employeeId);
            if (bound != null && !bound.getGroupId().equals(groupId)) {
                skipped.add(new AttendanceMemberSkipView(String.valueOf(employeeId),
                        row.empName(), boundGroupName(bound.getGroupId())));
                continue;
            }
            if (!existing.contains(employeeId)) {
                additions.add(employeeId);
            }
        }
        assertNotMixedAfter(existing, additions);
        for (Long employeeId : additions) {
            insert(groupId, employeeId);
        }
        return skipped;
    }

    /** 未挂名单的他组名 (组已删折空串) */
    private String boundGroupName(Long groupId) {
        AttendanceGroupEntity group = queryService.findGroupOrNull(groupId);
        return group == null ? OaConstants.EMPTY : group.getName();
    }

    private void insertMissing(Long groupId, Set<Long> employeeIds) {
        Set<Long> existing = employeeIdsOf(groupId);
        Set<Long> additions = new LinkedHashSet<>();
        for (Long employeeId : employeeIds) {
            if (!existing.contains(employeeId)) {
                additions.add(employeeId);
            }
        }
        assertNotMixedAfter(existing, additions);
        for (Long employeeId : additions) {
            insert(groupId, employeeId);
        }
    }

    /** 薪酬区混组闸 (V333): 最终成员集 = 原成员 ∪ 拟挂成员, 混有镇江保密区与普通部门人员 → ATT-1117 */
    private void assertNotMixedAfter(Set<Long> existing, Set<Long> additions) {
        if (additions.isEmpty()) {
            return;
        }
        Set<Long> finalMembers = new LinkedHashSet<>(existing);
        finalMembers.addAll(additions);
        zoneGuard.assertNotMixed(finalMembers);
    }

    /** 摘组: 全员必须在本组 (ATT-1012) → 逐人软删行; 回显组详情 */
    @Transactional
    public AttendanceGroupDetailView unbind(AttendanceMemberUnbindRequest req) {
        Long groupId = requireGroup(OrgIdUtils.parseOrNull(req.groupId()));
        Set<Long> employeeIds = factory.idSet(req.employeeIds());
        Set<Long> existing = employeeIdsOf(groupId);
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = employeeRows();
        for (Long employeeId : employeeIds) {
            if (!existing.contains(employeeId)) {
                throw AttendanceErrorCode.MEMBER_NOT_IN_GROUP.of(nameOf(employees, employeeId));
            }
        }
        payrollGuard.assertDetachSettled(employeeIds, Boolean.TRUE.equals(req.confirmUnsettled()));
        queryService.membersOf(groupId).stream()
                .filter(m -> employeeIds.contains(m.getEmployeeId()))
                .forEach(m -> memberMapper.deleteById(m.getId()));
        return queryService.groupDetail(groupId);
    }

    /**
     * 组保存物化差集 (save 专用): target 之外成员摘除、缺失成员补挂
     * (调用方已跑 assertBindable, 本方法不再判冲突)。
     * confirmDetach = 摘人待确认闸标志 (方案 v2 D7): 差集摘除先过闸, 被拒整次不落库。
     */
    @Transactional
    public void syncMembership(Long groupId, Set<Long> target, boolean confirmDetach) {
        Set<Long> existing = employeeIdsOf(groupId);
        zoneGuard.assertNotMixed(target);
        Set<Long> removals = new LinkedHashSet<>(existing);
        removals.removeAll(target);
        payrollGuard.assertDetachSettled(removals, confirmDetach);
        for (Long employeeId : target) {
            if (!existing.contains(employeeId)) {
                insert(groupId, employeeId);
            }
        }
        queryService.membersOf(groupId).stream()
                .filter(m -> !target.contains(m.getEmployeeId()))
                .forEach(m -> memberMapper.deleteById(m.getId()));
    }

    /**
     * Bindable 闸 (group/save 与 member/bind 共用单源): 员工存在 (ATT-1010) +
     * 在职 (ATT-1079, work_status 1~3, 花名册/组织删部门同口径) +
     * 未挂他组 (ATT-1011); selfGroupId null = 新建组, 已挂任何组都冲突。
     */
    @Transactional(readOnly = true)
    public void assertBindable(Set<Long> employeeIds, Long selfGroupId) {
        Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees = employeeRows();
        for (Long employeeId : employeeIds) {
            AttendanceEmployeeRefMapper.EmployeeRow row = employees.get(employeeId);
            if (row == null) {
                throw AttendanceErrorCode.EMPLOYEE_NOT_FOUND.of(employeeId);
            }
            assertOnDuty(row);
            AttendanceGroupMemberEntity bound = queryService.memberOfEmployee(employeeId);
            if (bound != null && !bound.getGroupId().equals(selfGroupId)) {
                throw AttendanceErrorCode.MEMBER_BOUND_OTHER.of(row.empName());
            }
        }
    }

    /** 在职闸 (ATT-1079; 挂组两路径与设班共用同一段比较, 口径单点) */
    private void assertOnDuty(AttendanceEmployeeRefMapper.EmployeeRow row) {
        if (row.workStatus() < AttendanceConstants.EMPLOYEE_ON_DUTY_MIN
                || row.workStatus() > AttendanceConstants.EMPLOYEE_ON_DUTY_MAX) {
            throw AttendanceErrorCode.EMPLOYEE_NOT_ON_DUTY.of(row.empName());
        }
    }

    /** 组存在闸 (查无 ATT-1001) */
    private Long requireGroup(Long groupId) {
        return requireGroupEntity(groupId).getId();
    }

    private AttendanceGroupEntity requireGroupEntity(Long groupId) {
        return AttendanceErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
    }

    private Set<Long> employeeIdsOf(Long groupId) {
        return queryService.membersOf(groupId).stream()
                .map(AttendanceGroupMemberEntity::getEmployeeId)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }

    private void insert(Long groupId, Long employeeId) {
        memberMapper.insert(factory.member(groupId, employeeId));
    }

    /** 报错文案人名 (维表缺失折 id 数字, 不空串) */
    private String nameOf(Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employees,
            Long employeeId) {
        AttendanceEmployeeRefMapper.EmployeeRow row = employees.get(employeeId);
        return row == null ? String.valueOf(employeeId) : row.empName();
    }

    /** 维表反查本地拼 Map (ArchUnit 零 Map 出参: 跨服务只走 allEmployeeRows List) */
    private Map<Long, AttendanceEmployeeRefMapper.EmployeeRow> employeeRows() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                AttendanceEmployeeRefMapper.EmployeeRow::employeeId, row -> row, (a, b) -> a));
    }
}
