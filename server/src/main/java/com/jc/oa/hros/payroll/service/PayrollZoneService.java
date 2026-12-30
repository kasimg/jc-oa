package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConfidentialConstants;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.enums.PayrollZoneEnum;
import com.jc.oa.hros.payroll.mapper.PayrollZoneRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollZoneClassificationSupport;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪酬区归属判定服务 (V333/V463):
 * 1) 保密区 = 组织架构「镇江保密区」部门子树 (含下级);
 * 2) 基地薪酬 (zone=2, base_id) = operating_enabled=true 的基地绑定组织节点及其子树;
 * 3) 管理区 (zone=0) = 排除保密区与全部已启用基地子树之外的人员 (未启用老基地仍留管理区)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollZoneService {

    /** 考勤组自动判区结果 */
    public enum AttendanceGroupZone {
        NORMAL,
        CONFIDENTIAL,
        BASE,
        MIXED;

        public PayrollZoneEnum toPayrollZoneOrNull() {
            return switch (this) {
                case NORMAL -> PayrollZoneEnum.NORMAL;
                case CONFIDENTIAL -> PayrollZoneEnum.CONFIDENTIAL;
                case BASE -> PayrollZoneEnum.BASE;
                case MIXED -> null;
            };
        }
    }

    /** 考勤组判区详细结果 (区 + 基地 id) */
    public record GroupZoneInfo(AttendanceGroupZone zone, Long baseId) {
        public static final GroupZoneInfo NORMAL_INFO = new GroupZoneInfo(AttendanceGroupZone.NORMAL, null);
        public static final GroupZoneInfo CONFIDENTIAL_INFO = new GroupZoneInfo(AttendanceGroupZone.CONFIDENTIAL, null);
        public static final GroupZoneInfo MIXED_INFO = new GroupZoneInfo(AttendanceGroupZone.MIXED, null);
    }

    /** 考勤组判区行 (group_id → 判区信息) */
    public record GroupZoneRow(long groupId, AttendanceGroupZone zone, Long baseId) {
        GroupZoneInfo toInfo() {
            return new GroupZoneInfo(zone, baseId);
        }
    }

    private final PayrollZoneRefMapper mapper;

    /** 保密区部门子树 id 集 */
    public Set<Long> confidentialDepartmentIds() {
        return new HashSet<>(mapper.departmentSubtreeIds(PayrollConfidentialConstants.CONFIDENTIAL_DEPT_NAME));
    }

    /** 已启用基地经营核算的部门→基地映射 (deptId -> baseId) */
    private Map<Long, Long> enabledBaseIdByDept() {
        List<PayrollZoneRefMapper.EnabledBaseRow> bases = mapper.enabledOperatingBases();
        if (bases.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<Long>> children = departmentChildrenMap();
        Map<Long, Long> out = new LinkedHashMap<>();
        for (PayrollZoneRefMapper.EnabledBaseRow base : bases) {
            if (base.deptId() != null) {
                for (Long deptId : PayrollZoneClassificationSupport.collectSubtree(base.deptId(), children)) {
                    out.put(deptId, base.id());
                }
            }
        }
        return out;
    }

    /** 已启用基地部门子树 id 集 (仅单一基地; 未启用或无部门返回空集) */
    public Set<Long> baseDepartmentIds(long baseId) {
        for (PayrollZoneRefMapper.EnabledBaseRow base : mapper.enabledOperatingBases()) {
            if (base.id() == baseId && base.deptId() != null) {
                return PayrollZoneClassificationSupport.collectSubtree(base.deptId(), departmentChildrenMap());
            }
        }
        return Set.of();
    }

    /** 已启用基地 id 集 */
    public Set<Long> enabledBaseIds() {
        Set<Long> out = new LinkedHashSet<>();
        for (PayrollZoneRefMapper.EnabledBaseRow base : mapper.enabledOperatingBases()) {
            out.add(base.id());
        }
        return out;
    }

    /** 单个员工所属已启用基地 id (不在已启用基地部门子树内 = null) */
    public Long baseIdOfEmployee(Long employeeId) {
        if (employeeId == null) return null;
        Long deptId = mapper.employeeDepartmentId(employeeId);
        return deptId == null ? null : enabledBaseIdByDept().get(deptId);
    }

    /** 单个员工当前是否在保密区部门子树内 (未删员工部门) */
    public boolean isConfidentialEmployee(Long employeeId) {
        if (employeeId == null) return false;
        Long deptId = mapper.employeeDepartmentId(employeeId);
        return deptId != null && confidentialDepartmentIds().contains(deptId);
    }

    /** 批量员工是否在保密区部门子树内 (返回保密区员工 id 集; 查无/已删员工不入) */
    public Set<Long> confidentialEmployeeIds(Collection<Long> employeeIds) {
        if (employeeIds == null || employeeIds.isEmpty()) return Set.of();
        Set<Long> deptIds = confidentialDepartmentIds();
        Set<Long> out = new HashSet<>();
        for (PayrollZoneRefMapper.EmployeeDeptRow row : mapper.employeeDepartments(employeeIds)) {
            if (row.departmentId() != null && deptIds.contains(row.departmentId())) out.add(row.employeeId());
        }
        return out;
    }

    /** 单考勤组自动判区 */
    public AttendanceGroupZone zoneOfGroup(Long attGroupId) { return zoneInfoOfGroup(attGroupId).zone(); }

    /** 单考勤组判区详情 (区 + 基地 id) */
    public GroupZoneInfo zoneInfoOfGroup(Long attGroupId) {
        if (attGroupId == null) return GroupZoneInfo.NORMAL_INFO;
        return PayrollZoneClassificationSupport.classifyGroup(mapper.attGroupBaseId(attGroupId),
                mapper.groupMemberDepts(attGroupId), confidentialDepartmentIds(), enabledBaseIdByDept(), enabledBaseIds());
    }

    /** 按「现有成员 ∪ 拟加入成员」判区 (成员加摘前预检混组) */
    public AttendanceGroupZone zoneOfMembersWith(Collection<Long> memberIds, Collection<Long> extraEmployeeIds) {
        Set<Long> all = new HashSet<>();
        if (memberIds != null) all.addAll(memberIds);
        if (extraEmployeeIds != null) all.addAll(extraEmployeeIds);
        if (all.isEmpty()) return AttendanceGroupZone.NORMAL;
        return PayrollZoneClassificationSupport.classifyEmployeeDepts(all, mapper.employeeDepartments(all),
                confidentialDepartmentIds(), enabledBaseIdByDept());
    }

    /** 全部考勤组判区 */
    public List<GroupZoneRow> allGroupZones() {
        Set<Long> confDepts = confidentialDepartmentIds();
        Map<Long, Long> baseByDept = enabledBaseIdByDept();
        Set<Long> enabledBases = enabledBaseIds();
        Map<Long, List<PayrollZoneRefMapper.GroupMemberDeptRow>> byGroup = new LinkedHashMap<>();
        for (PayrollZoneRefMapper.GroupMemberDeptRow row : mapper.allGroupMemberDepts()) {
            byGroup.computeIfAbsent(row.groupId(), k -> new ArrayList<>()).add(row);
        }
        List<GroupZoneRow> out = new ArrayList<>();
        for (PayrollZoneRefMapper.AttGroupBaseRow g : mapper.allAttGroupBases()) {
            GroupZoneInfo info = PayrollZoneClassificationSupport.classifyGroup(g.baseId(),
                    byGroup.getOrDefault(g.groupId(), List.of()), confDepts, baseByDept, enabledBases);
            out.add(new GroupZoneRow(g.groupId(), info.zone(), info.baseId()));
        }
        return out;
    }

    /** 当前区可配置的考勤组判区 */
    public boolean groupMatchesCurrentZone(GroupZoneInfo info) {
        if (info == null || info.zone() == AttendanceGroupZone.MIXED) {
            return false;
        }
        if (PayrollZoneHolder.isBase()) {
            return info.zone() == AttendanceGroupZone.BASE
                    && Objects.equals(info.baseId(), PayrollZoneHolder.currentBaseIdOrNull());
        }
        return info.zone().toPayrollZoneOrNull() == PayrollZoneHolder.current();
    }

    /** 考勤组显示名 (查无折 id 串, 报错文案用) */
    public String attGroupDisplayName(Long attGroupId) {
        String name = attGroupId == null ? null : mapper.attGroupName(attGroupId);
        return OaTexts.text(name == null ? attGroupId : name);
    }

    private Map<Long, List<Long>> departmentChildrenMap() {
        Map<Long, List<Long>> children = new LinkedHashMap<>();
        for (PayrollZoneRefMapper.DeptNodeRow row : mapper.allDepartments()) {
            if (row.parentId() != null) {
                children.computeIfAbsent(row.parentId(), k -> new ArrayList<>()).add(row.id());
            }
        }
        return children;
    }
}
