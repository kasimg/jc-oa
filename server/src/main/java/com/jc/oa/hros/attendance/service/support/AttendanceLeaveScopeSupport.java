package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.dto.AttendanceLeaveAssignView;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveScopeRefMapper;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 年假自动配给适用范围支撑 (2026-12-24; 同规章制度分配三维语义):
 * 三维全空 = 全员适用; 已配置维度之间 AND ——
 * 部门 (员工 department_id 命中已选部门子树, 含下级)、
 * 角色 (员工绑定 sys_user_id 直接持有的启用角色命中任一已选角色)、
 * 员工 (员工 sys_user_id 命中已选员工)。
 * 未绑定账号/未挂部门的员工只可能命中部门维度; 角色/员工维度 fail-closed。
 * 索引按一次配给任务构建一次 (全量部门/角色投影内存折叠), 逐员工匹配无额外查库。
 */
@Component
@RequiredArgsConstructor
public class AttendanceLeaveScopeSupport {

    private final AttendanceLeaveScopeRefMapper refMapper;

    /** 适用范围预计算索引 (部门子树 id 集 / 命中任一已选角色的用户 id 集 / 已选员工 id 集) */
    public record ScopeIndex(Set<Long> deptSubtreeIds, Set<Long> roleUserIds, Set<Long> userIds) {
    }

    /** 按当次方案适用范围构建索引 (每轮自动配给加载一次) */
    public ScopeIndex index(AttendanceLeaveAssignView scope) {
        return new ScopeIndex(
                scope.deptIds().isEmpty() ? Set.of() : deptSubtreeIds(scope.deptIds()),
                scope.roleIds().isEmpty() ? Set.of() : roleUserIds(scope.roleIds()),
                new HashSet<>(scope.userIds()));
    }

    /** 员工是否命中适用范围 (三维全空 = 全员; 已配维度 AND) */
    public boolean matches(AttendanceLeaveAssignView scope, AttendanceEmployeeRefMapper.EmployeeRow row,
            ScopeIndex index) {
        boolean deptOk = scope.deptIds().isEmpty()
                || (row.departmentId() != null && index.deptSubtreeIds().contains(row.departmentId()));
        boolean roleOk = scope.roleIds().isEmpty()
                || (row.sysUserId() != null && index.roleUserIds().contains(row.sysUserId()));
        boolean userOk = scope.userIds().isEmpty()
                || (row.sysUserId() != null && index.userIds().contains(row.sysUserId()));
        return deptOk && roleOk && userOk;
    }

    /** 已选部门展开为子树并集 (含自身; 未知 id 也保留以便与员工脏部门值对齐; 环防 visited) */
    private Set<Long> deptSubtreeIds(List<Long> selectedIds) {
        Map<Long, List<Long>> children = new LinkedHashMap<>();
        for (AttendanceLeaveScopeRefMapper.DeptRow row : refMapper.allDepartments()) {
            if (row.id() == null) {
                continue;
            }
            if (row.parentId() != null && row.parentId() != 0L) {
                children.computeIfAbsent(row.parentId(), k -> new ArrayList<>()).add(row.id());
            }
        }
        Set<Long> out = new HashSet<>(selectedIds);
        List<Long> queue = new ArrayList<>(selectedIds);
        for (int i = 0; i < queue.size(); i++) {
            for (Long childId : children.getOrDefault(queue.get(i), List.of())) {
                if (out.add(childId)) {
                    queue.add(childId);
                }
            }
        }
        return out;
    }

    /** 持有任一已选启用角色的用户 id 集 */
    private Set<Long> roleUserIds(List<Long> selectedRoleIds) {
        Set<Long> roles = new HashSet<>(selectedRoleIds);
        Set<Long> out = new HashSet<>();
        for (AttendanceLeaveScopeRefMapper.UserRoleRow row : refMapper.enabledUserRoles()) {
            if (row.userId() != null && row.roleId() != null && roles.contains(row.roleId())) {
                out.add(row.userId());
            }
        }
        return out;
    }
}