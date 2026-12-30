package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper.BaseRow;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveScopeRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceLeaveScopeRefMapper.DeptRow;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 基地组织树与启用基地索引辅助 (ticket 02): 仅供考勤域校验/门面解析启用基地及其部门子树.
 */
@Component
@RequiredArgsConstructor
public class AttendanceBaseOrgTreeSupport {

    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceLeaveScopeRefMapper deptRefMapper;

    public BaseRow requireEnabledBase(Long baseId) {
        if (baseId == null) {
            throw AttendanceErrorCode.GROUP_BASE_INVALID.of();
        }
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.id() == baseId && row.operatingEnabled()) {
                return row;
            }
        }
        throw AttendanceErrorCode.GROUP_BASE_INVALID.of();
    }

    public Long resolveEnabledBaseIdByDept(Long deptId) {
        if (deptId == null) {
            return null;
        }
        Map<Long, Long> parentById = parentMap();
        Map<Long, Long> baseByDept = enabledBaseIdByDeptMap();
        Set<Long> walked = new HashSet<>();
        Long cursor = deptId;
        while (cursor != null && walked.add(cursor)) {
            Long baseId = baseByDept.get(cursor);
            if (baseId != null) {
                return baseId;
            }
            cursor = parentById.get(cursor);
        }
        return null;
    }

    public Set<Long> allEnabledBaseSubtreeDepts() {
        Map<Long, List<Long>> children = childrenMap();
        Set<Long> all = new LinkedHashSet<>();
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.operatingEnabled() && row.deptId() != null) {
                all.addAll(collectSubtree(row.deptId(), children));
            }
        }
        return all;
    }

    public Set<Long> subtreeOf(Long rootDeptId) {
        return rootDeptId == null ? Set.of() : collectSubtree(rootDeptId, childrenMap());
    }

    private Map<Long, Long> parentMap() {
        Map<Long, Long> map = new LinkedHashMap<>();
        for (DeptRow row : deptRefMapper.allDepartments()) {
            if (row.id() != null && row.parentId() != null) {
                map.put(row.id(), row.parentId());
            }
        }
        return map;
    }

    private Map<Long, List<Long>> childrenMap() {
        Map<Long, List<Long>> children = new LinkedHashMap<>();
        for (DeptRow row : deptRefMapper.allDepartments()) {
            if (row.id() != null && row.parentId() != null) {
                children.computeIfAbsent(row.parentId(), k -> new ArrayList<>()).add(row.id());
            }
        }
        return children;
    }

    private Map<Long, Long> enabledBaseIdByDeptMap() {
        Map<Long, Long> map = new LinkedHashMap<>();
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.operatingEnabled() && row.deptId() != null) {
                map.put(row.deptId(), row.id());
            }
        }
        return map;
    }

    private static Set<Long> collectSubtree(Long rootId, Map<Long, List<Long>> children) {
        Set<Long> visited = new HashSet<>();
        Deque<Long> frontier = new ArrayDeque<>();
        frontier.add(rootId);
        while (!frontier.isEmpty()) {
            Long id = frontier.poll();
            if (visited.add(id)) {
                frontier.addAll(children.getOrDefault(id, List.of()));
            }
        }
        return visited;
    }
}
