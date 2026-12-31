package com.jc.oa.system.sysadmin.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.system.SystemConstants;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.hros.datascope.OrgScopeConstants;
import com.jc.oa.system.entity.SysRoleEntity;
import com.jc.oa.system.entity.SysUserRoleEntity;
import com.jc.oa.system.mapper.SysRoleMapper;
import com.jc.oa.system.mapper.SysUserRoleMapper;
import com.jc.oa.system.sysadmin.SysadminConstants;
import com.jc.oa.system.sysadmin.SysadminErrorCode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.BaseRow;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.PermNode;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.Resolved;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.RoleRow;
import com.jc.oa.system.sysadmin.dto.SysadminReadView.RolesResponse;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;
import com.jc.oa.common.base.OaTexts;

/**
 * 角色读映射 (契约 §1-C) —— sys_role + 载体点集 → 抓包 roles 行 / resolved 有效权限。
 *
 * <p>行序 = {@code order_num ASC, id ASC}; 本域 seed 把 order_num 灌成抓包行序秩
 * (business, pm, supplier, finance, admin, pdirector, bdirector, gm, hr, employee, pa),
 * 前端 hydrate 后角色表显示序与 {@code ref-sysadmin.png} 一致。</p>
 *
 * <p>resolved 语义与前端 {@code rolePoints} 同集: 有效点集 = 父点 ++ 自选点 (去重保序),
 * can = act: 去前缀 ++ 无前缀 can 形原样, menus = menu: 去前缀 ++ 仅以 page: 出现的键, 再过两代键投影
 * ({@link SysadminConstants#LEGACY_MENU_KEYS}); 管理员 menus 出 {@code [SystemConstants.WILDCARD]}
 * 且 can 需补 7 个目录外键 ({@link SysadminConstants#ADMIN_EXTRA_CAN}, §5-B 抓包事实 6 键 + D6 裁决补 asset.board)。</p>
 */
@Component
@RequiredArgsConstructor
public class SysadminRoleQuery {

    private final SysRoleMapper sysRoleMapper;
    private final SysUserRoleMapper sysUserRoleMapper;
    private final SysadminStore store;
    private final SysadminPermCatalog catalog;

    /** 工作汇报部门范围点词面 (与 ReportConstants.POINT_DEPT 的 act: 目录形态同值) */
    private static final String REPORT_DEPT_POINT = "act:report.dept";

    /** 全量角色, 抓包行序 */
    @Transactional(readOnly = true)
    public List<SysRoleEntity> ordered() {
        return sysRoleMapper.selectList(Wrappers.<SysRoleEntity>lambdaQuery()
                .orderByAsc(SysRoleEntity::getOrderNum).orderByAsc(SysRoleEntity::getId));
    }

    /** 按 role_key 取角色; 不存在 → SYS-0107 (写接口入口) */
    @Transactional(readOnly = true)
    public SysRoleEntity requireByKey(String code) {
        return SysadminErrorCode.ROLE_NOT_FOUND.require(sysRoleMapper.selectOne(
                Wrappers.<SysRoleEntity>lambdaQuery().eq(SysRoleEntity::getRoleKey, code)));
    }

    /** §1-C roles 段 */
    public List<RoleRow> roleRows() {
        Map<Long, Integer> userCount = userCountByRole();
        List<RoleRow> rows = new ArrayList<>();
        for (SysRoleEntity role : ordered()) {
            rows.add(toRow(role, userCount.getOrDefault(role.getId(), 0)));
        }
        return rows;
    }

    /** §1-C 完整响应体 (tree + roles + bases) */
    public RolesResponse rolesResponse() {
        List<PermNode> tree = catalog.tree();
        return new RolesResponse(tree, roleRows(), SysadminConstants.BASES);
    }

    /** role_key → 中文名, 含停用与自定义角色 (抓包 roleNames 11 条) */
    @Transactional(readOnly = true)
    public Map<String, String> roleNames() {
        Map<String, String> names = new LinkedHashMap<>();
        for (SysRoleEntity role : ordered()) {
            names.put(role.getRoleKey(), role.getName());
        }
        return names;
    }

    /** role_key → resolved.menus (抓包 menuMatrix; 管理员 [SystemConstants.WILDCARD]) */
    public Map<String, List<String>> menuMatrix() {
        Map<String, List<String>> matrix = new LinkedHashMap<>();
        for (SysRoleEntity role : ordered()) {
            matrix.put(role.getRoleKey(), resolved(role).menus());
        }
        return matrix;
    }

    /** 本角色自选点 (载体权威, 抓包原序) */
    public List<String> ownPoints(SysRoleEntity role) {
        return store.roleCarrier(role.getId()).points();
    }

    /** 本角色自选汇报部门节点 id (载体权威; 取消勾选权限点后仍保留, 生效看 effectiveReportDeptIds) */
    public List<String> ownReportDeptIds(SysRoleEntity role) {
        return store.roleCarrier(role.getId()).reportDeptIds();
    }

    /** 当前角色有效汇报部门范围: 有效点含 act:report.dept 才生效; 自选 ∪ 父角色自选 (父也须含点) */
    public List<String> effectiveReportDeptIds(SysRoleEntity role) {
        if (!effectivePoints(role).contains(REPORT_DEPT_POINT)) {
            return List.of();
        }
        LinkedHashSet<String> ids = new LinkedHashSet<>(ownReportDeptIds(role));
        if (role.getParentId() != null) {
            SysRoleEntity parent = sysRoleMapper.selectById(role.getParentId());
            if (parent != null && effectivePoints(parent).contains(REPORT_DEPT_POINT)) {
                ids.addAll(ownReportDeptIds(parent));
            }
        }
        return List.copyOf(ids);
    }

    /** 有效点集 = 父点 ++ 自选点 */
    public List<String> effectivePoints(SysRoleEntity role) {
        List<String> union = new ArrayList<>();
        if (role.getParentId() != null) {
            union.addAll(store.roleCarrier(role.getParentId()).points());
        }
        union.addAll(ownPoints(role));
        return dedup(union);
    }

    /** 数据范围基线 code (载体权威; 载体缺失时预置角色或 key 命中基线目录者回落 role_key)。 */
    public String baseOf(SysRoleEntity role) {
        String base = store.roleCarrier(role.getId()).base();
        if (base != null && !base.isBlank()) {
            return base;
        }
        boolean baselineKey = SysadminConstants.BASES.stream().anyMatch(b -> b.code().equals(role.getRoleKey()));
        return Boolean.TRUE.equals(role.getIsPreset()) || baselineKey ? role.getRoleKey() : SystemConstants.BASE_EMPLOYEE;
    }

    /** 建号默认数据域档: 角色基线 scope=all → 档 1 全部; 其余 → 档 5 仅个人。 */
    public int defaultDataScopeOf(SysRoleEntity role) {
        return PermissionConstants.SCOPE_ALL.equals(SysadminConstants.baseOf(baseOf(role)).scope())
                ? OrgScopeConstants.SCOPE_ALL : OrgScopeConstants.SCOPE_OWN;
    }

    /** 有效权限视图 (role-points / role-create 变更后回灌用) */
    public Resolved resolved(SysRoleEntity role) {
        SysRoleEntity parent = role.getParentId() == null ? null : sysRoleMapper.selectById(role.getParentId());
        return toResolved(role, effectivePoints(role), parent == null ? EMPTY : parent.getRoleKey());
    }

    private RoleRow toRow(SysRoleEntity role, int users) {
        List<String> own = ownPoints(role);
        SysRoleEntity parent = role.getParentId() == null ? null : sysRoleMapper.selectById(role.getParentId());
        String parentKey = parent == null ? null : parent.getRoleKey();
        List<String> inherited = parent == null ? List.of() : store.roleCarrier(parent.getId()).points();
        List<String> children = new ArrayList<>();
        for (SysRoleEntity child : sysRoleMapper.selectList(
                Wrappers.<SysRoleEntity>lambdaQuery().eq(SysRoleEntity::getParentId, role.getId()))) {
            children.add(child.getRoleKey());
        }
        boolean preset = Boolean.TRUE.equals(role.getIsPreset());
        return new RoleRow(baseOf(role), role.getRoleKey(), OaTexts.text(role.getRemark()),
                role.getName(), preset ? null : parentKey, own, ownReportDeptIds(role), preset,
                isEnabled(role), 1, users, inherited, children,
                toResolved(role, dedup(concat(inherited, own)), parentKey == null ? EMPTY : parentKey));
    }

    private Resolved toResolved(SysRoleEntity role, List<String> union, String parentKey) {
        boolean admin = SysadminConstants.ADMIN_ROLE.equals(role.getRoleKey());
        List<String> can = new ArrayList<>();
        List<String> menuKeys = new ArrayList<>();
        List<String> pageKeys = new ArrayList<>();
        for (String point : union) {
            if (point.startsWith(SystemConstants.ACT_PREFIX)) {
                can.add(point.substring(4));
            } else if (point.startsWith(SystemConstants.MENU_PREFIX)) {
                menuKeys.add(point.substring(5));
            } else if (point.startsWith(SystemConstants.PAGE_PREFIX)) {
                pageKeys.add(point.substring(5));
            }
        }
        addRawCanPoints(union, can);
        if (admin) {
            can.addAll(SysadminConstants.ADMIN_EXTRA_CAN);
        }
        List<String> pageOnly = pageKeys.stream().filter(p -> !menuKeys.contains(p)).toList();
        List<String> menus = admin ? List.of(SystemConstants.WILDCARD) : projectMenus(concat(menuKeys, pageOnly));
        BaseRow base = SysadminConstants.baseOf(baseOf(role));
        return new Resolved(role.getRoleKey(), base.code(), role.getName(), base.money(), base.scope(),
                dedup(can), menus, parentKey, isEnabled(role), Boolean.TRUE.equals(role.getIsPreset()));
    }

    private static void addRawCanPoints(List<String> union, List<String> can) {
        for (String point : union) {
            if (!isCatalogPrefixed(point)) {
                can.add(point);
            }
        }
    }

    private static boolean isCatalogPrefixed(String point) {
        return point.startsWith(SystemConstants.ACT_PREFIX) || point.startsWith(SystemConstants.MENU_PREFIX)
                || point.startsWith(SystemConstants.PAGE_PREFIX) || point.startsWith(SystemConstants.GRP_PREFIX);
    }

    private static List<String> projectMenus(List<String> keys) {
        List<String> projected = new ArrayList<>(keys);
        for (String key : keys) {
            String modern = SysadminConstants.LEGACY_MENU_KEYS.get(key);
            if (modern != null) {
                projected.add(modern);
            }
        }
        return dedup(projected);
    }

    /** 每角色挂载账号数 */
    @Transactional(readOnly = true)
    public Map<Long, Integer> userCountByRole() {
        Map<Long, Integer> counts = new LinkedHashMap<>();
        effectiveRoleByUser().values().forEach(roleId -> counts.merge(roleId, 1, Integer::sum));
        return counts;
    }

    /** 用户-角色绑定行 (按 link id 升序, 同 userId 末位即有效 roleId) */
    public record RoleLink(Long userId, Long roleId) { }

    /** userId → 有效 roleId (若历史脏出多行则取最大 id 行为准) */
    @Transactional(readOnly = true)
    public Map<Long, Long> effectiveRoleByUser() {
        Map<Long, Long> byUser = new LinkedHashMap<>();
        userRoleLinksOrdered().forEach(link -> byUser.put(link.userId(), link.roleId()));
        return byUser;
    }

    /** 按单 userId 定点查询有效 roleId (多行脏数据时取最大 id) */
    @Transactional(readOnly = true)
    public Long effectiveRoleIdOf(Long userId) {
        if (userId == null) {
            return null;
        }
        List<SysUserRoleEntity> links = sysUserRoleMapper.selectList(Wrappers.<SysUserRoleEntity>lambdaQuery()
                .eq(SysUserRoleEntity::getUserId, userId).orderByDesc(SysUserRoleEntity::getId)
                .last(OaConstants.SQL_LIMIT_ONE));
        return links.isEmpty() ? null : links.get(0).getRoleId();
    }

    /** 按主键定点查询单个角色 */
    @Transactional(readOnly = true)
    public SysRoleEntity roleById(Long roleId) {
        return roleId == null ? null : sysRoleMapper.selectById(roleId);
    }

    /** 全量用户-角色绑定 (按 link id 升序; 返回具名 record 列表满足 ArchUnit 禁返回 Map 约束) */
    @Transactional(readOnly = true)
    public List<RoleLink> userRoleLinksOrdered() {
        List<RoleLink> out = new ArrayList<>();
        for (SysUserRoleEntity link : sysUserRoleMapper.selectList(
                Wrappers.<SysUserRoleEntity>lambdaQuery().orderByAsc(SysUserRoleEntity::getId))) {
            out.add(new RoleLink(link.getUserId(), link.getRoleId()));
        }
        return out;
    }

    /** roleId → roleKey (一次读全表, 供账号行 role 列) */
    @Transactional(readOnly = true)
    public Map<Long, String> keyById() {
        Map<Long, String> map = new LinkedHashMap<>();
        for (SysRoleEntity role : ordered()) {
            map.put(role.getId(), role.getRoleKey());
        }
        return map;
    }

    public static boolean isEnabled(SysRoleEntity role) {
        return role.getStatus() == null || role.getStatus() == 0;
    }

    private static List<String> concat(List<String> first, List<String> second) {
        List<String> all = new ArrayList<>(first);
        all.addAll(second);
        return all;
    }

    private static List<String> dedup(List<String> values) {
        Set<String> seen = new LinkedHashSet<>(values);
        return new ArrayList<>(seen);
    }
}
