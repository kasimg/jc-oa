package com.jc.oa.report.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 部门汇报可见范围折叠 (纯函数, 零注入): 起点 = 角色有效部门范围节点集 (多个根, 跨部门并集),
 * 沿 hros_department 父链向下取各根整棵子树 (含自身), 再把子树内员工的账号 id / 部门 id 折成
 * 可见集。口径与 OrgDataScopeService 的部门子树一致, 每请求现算不缓存。
 */
public final class ReportDeptScopeSupport {

    private ReportDeptScopeSupport() {
    }

    /** 多个根节点的部门子树并集 (含各根自身; BFS + visited 防脏数据成环与重复) */
    public static Set<Long> subtreeDeptIds(List<ReportEmployeeRefMapper.DeptRow> rows,
            Collection<Long> roots) {
        Map<Long, List<Long>> byParent = new LinkedHashMap<>();
        for (ReportEmployeeRefMapper.DeptRow row : rows) {
            byParent.computeIfAbsent(row.parentId() == null ? 0L : row.parentId(),
                    key -> new ArrayList<>()).add(row.id());
        }
        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>(roots);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            byParent.getOrDefault(current, List.of()).forEach(queue::add);
        }
        return visited;
    }

    /** 单根便捷重载 (筛选某部门子树 / 旧调用) */
    public static Set<Long> subtreeDeptIds(List<ReportEmployeeRefMapper.DeptRow> rows, long rootId) {
        return subtreeDeptIds(rows, List.of(rootId));
    }

    /** 指定部门 id 集内的提交人账号 id 集 (已是子树 id 集时直接折叠) */
    public static Set<Long> reporterUserIdsInDepts(
            List<ReportEmployeeRefMapper.ReporterDeptRow> reporters, Set<Long> deptIds) {
        Set<Long> userIds = new HashSet<>();
        for (ReportEmployeeRefMapper.ReporterDeptRow row : reporters) {
            if (row.departmentId() != null && deptIds.contains(row.departmentId())) {
                userIds.add(row.sysUserId());
            }
        }
        return userIds;
    }

    /** 角色部门范围根节点 id 串表 → 正整数集合 (去重保序; 非法项忽略, 不抛) */
    public static Set<Long> parseRootIds(List<String> raw) {
        LinkedHashSet<Long> out = new LinkedHashSet<>();
        for (String value : raw == null ? List.<String>of() : raw) {
            Long id = parseDeptId(value);
            if (id != null) {
                out.add(id);
            }
        }
        return out;
    }

    /** 单个部门 id 串 → 正整数; 非法/非正返回 null */
    public static Long parseDeptId(String raw) {
        String text = OaTexts.trim(raw);
        try {
            long id = Long.parseLong(text);
            return id > 0 ? id : null;
        } catch (NumberFormatException e) {
            // swallow-ok: 非法部门 id 视同不可见/不存在, 上层统一折空页
            return null;
        }
    }
}