package com.jc.oa.hros.datascope;

import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.hros.org.OrgConstants;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.ArrayList;

/**
 * 组织数据域解析 (permission-governance §12, 方案 D: 数据域挂账号):
 * 登录人账号档位 → 可见组织节点集/员工 id 集。四域 (personnel/attendance/payroll/recruitment)
 * 读侧域内闸消费本服务 —— 键级 policy scope 维持 all (ScopeMatrix 登记口径「复刻域自带
 * 身份闸, 不吃行裁」, 组织域闸与 self 反查同族), 裁剪以 where in/内存过滤落在域内装配。
 *
 * <p>白名单四条 (§12.2): 登录人无员工档 = 空集; admin 角色恒全部; 无边界祖先在
 * 「所在分公司子树」档 = 全部; 其余收窄档缺归属即不可见。判定全内存折叠
 * (组织/员工各一次全量, 几百行级), 每请求现算不缓存。</p>
 */
@Service
@RequiredArgsConstructor
public class OrgDataScopeService {

    /** 单源 SysadminConstants.ADMIN_ROLE (common/hros 层不可引 system, 字面量由金矩阵 11 基线钉) */
    private static final String ADMIN_ROLE_KEY = OrgScopeConstants.ADMIN_ROLE_KEY;

    private final OrgScopeRefMapper refMapper;
    private final RoleViewSource roles;

    /**
     * 当前请求可见集 (域内闸便捷入口): 会话 userId + RoleView.roleKey 一次取齐。
     * RoleView 经 ThreadLocal 记忆化 (AuthContextFilter 请求内多次调用零重复装配)。
     */
    @Transactional(readOnly = true)
    public OrgScopeResult current() {
        RoleView view = roles.current();
        return scopeOf(ActorUtils.idOrNull(), view == null ? null : view.roleKey());
    }

    /** 员工侧行白名单 (null = 不受限; 空集 = 全拒, 调用方短路空页) —— 四域 QueryService 域内闸用 */
    @Transactional(readOnly = true)
    public Set<Long> visibleEmployeeIdsOrNull() {
        OrgScopeResult scope = current();
        return scope.restricted() ? scope.employeeIds() : null;
    }

    /**
     * 组织节点白名单 (招聘等经岗位/部门归属的行判此集; null = 不受限; 空集 = 全拒)。
     * 受限档缺部门集 (仅个人档, deptIds 无意义) 返回空集 = 该域全拒, 不与「不受限」混同。
     */
    @Transactional(readOnly = true)
    public Set<Long> visibleDeptIdsOrNull() {
        OrgScopeResult scope = current();
        if (!scope.restricted()) {
            return null;
        }
        return scope.deptIds() == null ? Set.of() : scope.deptIds();
    }

    /**
     * 登录人可见集。userId 空 (无会话) 或账号查无 → 空集; admin → 全部;
     * 档位缺省/1 = 全部; 非法档位值 (脏数据) → 空集 (fail-closed)。
     *
     * @param roleKey 当前会话角色键 (RoleView.roleKey; admin 恒全部)
     */
    @Transactional(readOnly = true)
    public OrgScopeResult scopeOf(Long userId, String roleKey) {
        if (userId == null) {
            return OrgScopeResult.none();
        }
        if (ADMIN_ROLE_KEY.equals(roleKey)) {
            return OrgScopeResult.all();
        }
        Integer raw = refMapper.dataScopeOfUser(userId);
        if (raw == null || raw == OrgScopeConstants.SCOPE_ALL) {
            return OrgScopeResult.all();
        }
        return switch (raw) {
            case OrgScopeConstants.SCOPE_MANUAL -> manualOf(userId);
            case OrgScopeConstants.SCOPE_OWN -> ownOnly(userId);
            case OrgScopeConstants.SCOPE_DEPT, OrgScopeConstants.SCOPE_DEPT_SUBTREE,
                    OrgScopeConstants.SCOPE_BRANCH -> orgScoped(userId, raw);
            default -> OrgScopeResult.none();
        };
    }

    /** 档位 5 仅个人: 行归属员工 = 自己 (无员工档 → 空集) */
    private OrgScopeResult ownOnly(long userId) {
        OrgScopeRefMapper.EmpDeptRef self = refMapper.empByUser(userId);
        if (self == null) {
            return OrgScopeResult.none();
        }
        return OrgScopeResult.ofEmployees(Set.of(self.employeeId()));
    }

    /** 档位 2 手动清单: 勾选节点子树并集 (清单空 = 空集, 不放行) */
    private OrgScopeResult manualOf(long userId) {
        List<Long> nodes = refMapper.scopeNodes(userId);
        if (nodes.isEmpty()) {
            return OrgScopeResult.none();
        }
        List<OrgScopeRefMapper.DeptRow> rows = refMapper.allDepartments();
        Set<Long> deptIds = new HashSet<>();
        for (Long node : nodes) {
            subtree(rows, node, deptIds);
        }
        return fold(deptIds);
    }

    /** 档位 3/4/6: 本部门 / 本部门及以下 / 所在分公司子树 (无员工档或未挂部门 → 空集) */
    private OrgScopeResult orgScoped(long userId, int scope) {
        OrgScopeRefMapper.EmpDeptRef self = refMapper.empByUser(userId);
        if (self == null || self.departmentId() == null) {
            return OrgScopeResult.none();
        }
        List<OrgScopeRefMapper.DeptRow> rows = refMapper.allDepartments();
        if (scope == OrgScopeConstants.SCOPE_BRANCH) {
            Long boundary = nearestBoundary(rows, self.departmentId());
            if (boundary == null) {
                return OrgScopeResult.all();
            }
            Set<Long> deptIds = new HashSet<>();
            subtree(rows, boundary, deptIds);
            return fold(deptIds);
        }
        Set<Long> deptIds = new HashSet<>();
        if (scope == OrgScopeConstants.SCOPE_DEPT) {
            deptIds.add(self.departmentId());
        } else {
            subtree(rows, self.departmentId(), deptIds);
        }
        return fold(deptIds);
    }

    /** 组织集 → 组织集 + 集内员工 id 集 (未挂部门员工不在任何收窄集内, 行不可见) */
    private OrgScopeResult fold(Set<Long> deptIds) {
        Set<Long> employeeIds = new HashSet<>();
        for (OrgScopeRefMapper.EmpDeptRef emp : refMapper.allEmployees()) {
            if (emp.departmentId() != null && deptIds.contains(emp.departmentId())) {
                employeeIds.add(emp.employeeId());
            }
        }
        return OrgScopeResult.ofDepts(deptIds, employeeIds);
    }

    /** 以 root 为根的子树 (含自身) → out (全量行内存 BFS + visited 防脏环, 同 OrgDepartmentQueryService.subtree) */
    private static void subtree(List<OrgScopeRefMapper.DeptRow> rows, long rootId, Set<Long> out) {
        Map<Long, List<OrgScopeRefMapper.DeptRow>> byParent = new LinkedHashMap<>();
        for (OrgScopeRefMapper.DeptRow row : rows) {
            byParent.computeIfAbsent(row.parentId() == null ? 0L : row.parentId(), k -> new ArrayList<>())
                    .add(row);
        }
        Deque<Long> queue = new ArrayDeque<>();
        Set<Long> visited = new HashSet<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long current = queue.poll();
            if (!visited.add(current)) {
                continue;
            }
            out.add(current);
            byParent.getOrDefault(current, List.of()).forEach(row -> queue.add(row.id()));
        }
    }

    /** 挂点沿父链向上最近的边界类型节点 (5/6/7); 找不到 (总部) → null = 全部 */
    private static Long nearestBoundary(List<OrgScopeRefMapper.DeptRow> rows, long deptId) {
        Map<Long, OrgScopeRefMapper.DeptRow> byId = new LinkedHashMap<>();
        for (OrgScopeRefMapper.DeptRow row : rows) {
            byId.put(row.id(), row);
        }
        Set<Long> walked = new HashSet<>();
        OrgScopeRefMapper.DeptRow cursor = byId.get(deptId);
        while (cursor != null && walked.add(cursor.id())) {
            if (cursor.category() != null && OrgConstants.BOUNDARY_CATEGORIES.contains(cursor.category())) {
                return cursor.id();
            }
            cursor = cursor.parentId() == null ? null : byId.get(cursor.parentId());
        }
        return null;
    }
}
