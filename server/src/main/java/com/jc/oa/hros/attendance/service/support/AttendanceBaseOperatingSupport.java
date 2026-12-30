package com.jc.oa.hros.attendance.service.support;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthMemberEntity;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper.UserRow;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMonthMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMonthMemberMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.AttendanceQueryService;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地考勤历史快照与只读索引支撑 (ticket 02):
 * 按 hros_att_group.base_id 与封账固化的 hros_att_group_month.base_id 圈定成员,
 * 绕开 HQ 组织数据域 (OrgDataScopeService).
 */
@Component
@RequiredArgsConstructor
public class AttendanceBaseOperatingSupport {

    private final AttendanceGroupMapper groupMapper;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceGroupMonthMapper groupMonthMapper;
    private final AttendanceGroupMonthMemberMapper snapshotMapper;
    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceQueryService queryService;

    /** 基地某组某月封账快照行 (可空) */
    public AttendanceGroupMonthEntity findGroupMonth(long groupId, int year, int month) {
        return groupMonthMapper.selectOne(Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                .eq(AttendanceGroupMonthEntity::getGroupId, groupId)
                .eq(AttendanceGroupMonthEntity::getStatYear, year)
                .eq(AttendanceGroupMonthEntity::getStatMonth, month)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    /** 某月归属指定基地的已封账行 (hros_att_group_month.base_id = baseId AND sealed = true) */
    public List<AttendanceGroupMonthEntity> sealedGroupMonthsOfBase(long baseId, Integer year, Integer month) {
        return groupMonthMapper.selectList(Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                .eq(AttendanceGroupMonthEntity::getBaseId, baseId)
                .eq(AttendanceGroupMonthEntity::getSealed, Boolean.TRUE)
                .eq(year != null, AttendanceGroupMonthEntity::getStatYear, year)
                .eq(month != null, AttendanceGroupMonthEntity::getStatMonth, month));
    }

    /** 某员工在指定年月是否落在已封账快照中 */
    public AttendanceGroupMonthEntity sealedMonthForEmployee(long employeeId, int year, int month) {
        List<AttendanceGroupMonthEntity> sealed = groupMonthMapper.selectList(
                Wrappers.<AttendanceGroupMonthEntity>lambdaQuery()
                        .eq(AttendanceGroupMonthEntity::getStatYear, year)
                        .eq(AttendanceGroupMonthEntity::getStatMonth, month)
                        .eq(AttendanceGroupMonthEntity::getSealed, Boolean.TRUE));
        if (sealed.isEmpty()) {
            return null;
        }
        Set<Long> gmIds = sealed.stream().map(AttendanceGroupMonthEntity::getId).collect(Collectors.toSet());
        AttendanceGroupMonthMemberEntity snap = snapshotMapper.selectOne(
                Wrappers.<AttendanceGroupMonthMemberEntity>lambdaQuery()
                        .in(AttendanceGroupMonthMemberEntity::getGroupMonthId, gmIds)
                        .eq(AttendanceGroupMonthMemberEntity::getEmployeeId, employeeId)
                        .last(OaConstants.SQL_LIMIT_ONE));
        if (snap == null) {
            return null;
        }
        return sealed.stream().filter(r -> r.getId().equals(snap.getGroupMonthId())).findFirst().orElse(null);
    }

    /** 指定封账行的快照成员 id 集 */
    public List<Long> snapshotMemberIds(long groupMonthId) {
        return snapshotMapper.selectList(Wrappers.<AttendanceGroupMonthMemberEntity>lambdaQuery()
                        .eq(AttendanceGroupMonthMemberEntity::getGroupMonthId, groupMonthId))
                .stream()
                .map(AttendanceGroupMonthMemberEntity::getEmployeeId)
                .toList();
    }

    /** 员工/用户显示名只读索引 (避免 service 返回 Map) */
    public static final class BaseNameIndex {
        private final Map<Long, String> employees;
        private final Map<Long, String> users;

        BaseNameIndex(Map<Long, String> employees, Map<Long, String> users) {
            this.employees = employees;
            this.users = users;
        }

        public String employee(Long id) { return id == null ? null : employees.get(id); }
        public String user(Long id) { return id == null ? null : users.get(id); }
    }

    /** 基地在挂成员→考勤组只读索引 */
    public static final class GroupBindingIndex {
        private final Map<Long, Long> byEmployee;

        GroupBindingIndex(Map<Long, Long> byEmployee) {
            this.byEmployee = byEmployee;
        }

        public Set<Long> employeeIds() { return byEmployee.keySet(); }
        public void copyInto(Map<Long, Long> target) { target.putAll(byEmployee); }
    }

    /** 基地已封账快照只读索引 */
    public static final class SealedKeyIndex {
        private final Map<String, AttendanceGroupMonthEntity> byKey;
        private final Set<Long> employeeIds;

        SealedKeyIndex(Map<String, AttendanceGroupMonthEntity> byKey, Set<Long> employeeIds) {
            this.byKey = byKey;
            this.employeeIds = employeeIds;
        }

        public AttendanceGroupMonthEntity get(long empId, int year, int month) {
            return byKey.get(sealKey(empId, year, month));
        }

        public Set<Long> employeeIds() { return employeeIds; }
        public void put(long empId, int year, int month, AttendanceGroupMonthEntity row) {
            byKey.put(sealKey(empId, year, month), row);
            employeeIds.add(empId);
        }
    }

    /** 解析基地在指定年月可见的员工与封账态 */
    public SealedKeyIndex sealedKeyIndex(long baseId, Integer year, Integer month) {
        Map<String, AttendanceGroupMonthEntity> out = new LinkedHashMap<>();
        Set<Long> empIds = new LinkedHashSet<>();
        List<AttendanceGroupMonthEntity> sealedRows = sealedGroupMonthsOfBase(baseId, year, month);
        if (sealedRows.isEmpty()) {
            return new SealedKeyIndex(out, empIds);
        }
        Map<Long, AttendanceGroupMonthEntity> byId = sealedRows.stream()
                .collect(Collectors.toMap(AttendanceGroupMonthEntity::getId, Function.identity(), (a, b) -> a));
        List<AttendanceGroupMonthMemberEntity> snaps = snapshotMapper.selectList(
                Wrappers.<AttendanceGroupMonthMemberEntity>lambdaQuery()
                        .in(AttendanceGroupMonthMemberEntity::getGroupMonthId, byId.keySet()));
        for (AttendanceGroupMonthMemberEntity snap : snaps) {
            AttendanceGroupMonthEntity gm = byId.get(snap.getGroupMonthId());
            if (gm != null) {
                out.put(sealKey(snap.getEmployeeId(), gm.getStatYear(), gm.getStatMonth()), gm);
                empIds.add(snap.getEmployeeId());
            }
        }
        return new SealedKeyIndex(out, empIds);
    }

    public static String sealKey(long empId, int year, int month) {
        return empId + ":" + year + ":" + month;
    }

    /** 基地当前全部考勤组 id 集 */
    public List<AttendanceGroupEntity> groupsOfBase(long baseId) {
        return groupMapper.selectList(Wrappers.<AttendanceGroupEntity>lambdaQuery()
                .eq(AttendanceGroupEntity::getBaseId, baseId)
                .orderByAsc(AttendanceGroupEntity::getId));
    }

    /** 基地当前全部在挂成员 id -> groupId */
    public GroupBindingIndex groupBindingIndex(long baseId) {
        List<Long> groupIds = groupsOfBase(baseId).stream().map(AttendanceGroupEntity::getId).toList();
        if (groupIds.isEmpty()) {
            return new GroupBindingIndex(Map.of());
        }
        Map<Long, Long> map = memberMapper.selectList(Wrappers.<AttendanceGroupMemberEntity>lambdaQuery()
                        .in(AttendanceGroupMemberEntity::getGroupId, groupIds))
                .stream()
                .collect(Collectors.toMap(AttendanceGroupMemberEntity::getEmployeeId,
                        AttendanceGroupMemberEntity::getGroupId, (a, b) -> a, LinkedHashMap::new));
        return new GroupBindingIndex(map);
    }

    public BaseNameIndex nameIndex() {
        Map<Long, String> employees = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, EmployeeRow::empName, (a, b) -> a));
        Map<Long, String> users = baseRefMapper.allUsers().stream()
                .collect(Collectors.toMap(UserRow::id,
                        u -> OaTexts.hasText(u.nickname()) ? u.nickname() : OaTexts.text(u.username()),
                        (a, b) -> a));
        return new BaseNameIndex(employees, users);
    }

    /** 装配基地月报行视图 */
    public AttendanceMonthlyView toMonthlyView(AttendanceMonthlyEntity m, BaseNameIndex names,
            AttendanceGroupMonthEntity sealedRow) {
        boolean sealed = sealedRow != null && Boolean.TRUE.equals(sealedRow.getSealed());
        return AttendanceMapping.monthlyView(m, names.employee(m.getEmployeeId()), sealed,
                sealed ? sealedRow.getSealedAt() : null, names.user(m.getConfirmedBy()));
    }
}
