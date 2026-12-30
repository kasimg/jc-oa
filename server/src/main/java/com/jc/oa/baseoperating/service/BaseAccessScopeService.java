package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.entity.BaseUserScopeEntity;
import com.jc.oa.baseoperating.entity.BaseUserScopeItemEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper.DeptRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingUserRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingUserRefMapper.UserRow;
import com.jc.oa.baseoperating.mapper.BaseUserScopeItemMapper;
import com.jc.oa.baseoperating.mapper.BaseUserScopeMapper;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.security.ActorUtils;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地访问范围解析与鉴权单源服务（ADR-0016; 供 Tickets 01–12 复用）。
 *
 * <p>规则:
 * 1) 供应商 / 未登录 / 无基地归属且无显式授权 → 空集（fail-closed）；
 * 2) 普通基地人员默认仅访问其员工所属部门沿父链绑定的已启用基地；
 * 3) 总部兼管人员按账号配置（SPECIFIED 指定基地 / ALL 全部已启用基地），完全独立于人事组织数据域；
 * 4) 管理员角色（admin）可见全部已启用基地；
 * 5) 单基地查询/写入严禁因 baseId 为空而放宽为全部基地（BASEOP-1003）。</p>
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseAccessScopeService {

    /** 账号解析后的基地访问范围结果 */
    public record BaseAccessScope(String scopeMode, boolean allEnabledBases,
            Long ownBaseId, Set<Long> allowedBaseIds) {

        public static BaseAccessScope none() {
            return new BaseAccessScope(BaseOperatingConstants.SCOPE_NONE, false, null, Set.of());
        }

        public boolean isEmpty() {
            return allowedBaseIds.isEmpty();
        }

        public boolean allows(Long baseId) {
            return baseId != null && allowedBaseIds.contains(baseId);
        }
    }

    private final RoleViewSource roles;
    private final BaseOperatingAccessValidator accessValidator;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final BaseOperatingOrgRefMapper orgRefMapper;
    private final BaseOperatingEmpRefMapper empRefMapper;
    private final BaseOperatingUserRefMapper userRefMapper;
    private final BaseUserScopeMapper userScopeMapper;
    private final BaseUserScopeItemMapper userScopeItemMapper;

    /** 当前会话账号的基地访问范围 */
    public BaseAccessScope current() {
        RoleView role = roles.current();
        return scopeOf(ActorUtils.idOrNull(), role == null ? null : role.roleKey());
    }

    /** 解析指定账号的基地访问范围 */
    public BaseAccessScope scopeOf(Long userId, String roleKey) {
        if (userId == null || BaseOperatingConstants.ROLE_SUPPLIER.equals(roleKey)) {
            return BaseAccessScope.none();
        }
        UserRow user = userRefMapper.findById(userId);
        if (user == null || Integer.valueOf(BaseOperatingConstants.USER_TYPE_SUPPLIER).equals(user.userType())) {
            return BaseAccessScope.none();
        }
        List<BaseRow> allBases = baseRefMapper.allBases();
        Set<Long> enabledIds = enabledBaseIds(allBases);
        Long ownBaseId = resolveOwnBaseId(userId, allBases);
        if (BaseOperatingConstants.ROLE_ADMIN.equals(roleKey)) {
            return new BaseAccessScope(BaseOperatingConstants.SCOPE_ADMIN, true, ownBaseId, enabledIds);
        }
        return resolveNonAdminScope(userId, ownBaseId, enabledIds);
    }

    /** 当前账号可见的已启用基地 id 集 */
    public Set<Long> visibleBaseIds() {
        return current().allowedBaseIds();
    }

    /** 校验当前账号持有任一所需基地经营功能点（缺失抛 BASEOP-1007） */
    public void requireAnyPoint(String... points) {
        accessValidator.requireAnyPoint(points);
    }

    /**
     * 单基地读写护栏（Tickets 01–12 单基地接口共用）：
     * baseId 必传（BASEOP-1003）→ 必须已启用基地经营核算（BASEOP-1002）→ 必须在当前账号范围内（BASEOP-1001）。
     */
    public long requireBaseAccess(Long baseId) {
        BaseRow target = baseId == null ? null : findBase(baseId);
        return accessValidator.requireBaseAccess(baseId, target, current().allowedBaseIds());
    }

    /** 校验目标记录（如考勤组、月封账快照、员工）的基地归属与已授权基地一致 */
    public void requireSameBase(long verifiedBaseId, Long recordBaseId) {
        accessValidator.requireSameBase(verifiedBaseId, recordBaseId);
    }

    /** 校验并合并 Query 与 Body 的 baseId（不一致防篡改拒 BASEOP-1001） */
    public long requireSingleBaseAccess(Long queryBaseId, Long bodyBaseId) {
        return requireBaseAccess(accessValidator.resolveSingleBaseId(queryBaseId, bodyBaseId));
    }

    /** 校验基地考勤导出路径严格归属目标基地目录 */
    public void assertBaseScopedExportPath(long verifiedBaseId, String rawPath) {
        accessValidator.assertBaseScopedExportPath(verifiedBaseId, rawPath);
    }

    /**
     * 多基地台账/汇总筛选护栏：
     * 指定 baseId 时校验其已启用且在权限内；未指定时仅返回当前账号有权基地集（绝不放宽为全基地）。
     */
    public Set<Long> resolveFilterBaseIds(Long requestedBaseId) {
        BaseAccessScope scope = current();
        if (requestedBaseId != null) {
            requireBaseAccess(requestedBaseId);
            return Set.of(requestedBaseId);
        }
        return scope.allowedBaseIds();
    }

    /** 解析员工当前在职所属部门对应已启用基地（无员工档/非在职/总部/未启用 = null） */
    public Long resolveOwnBaseId(Long userId) {
        return resolveOwnBaseId(userId, baseRefMapper.allBases());
    }

    /** 解析部门节点所属的已启用基地（无挂接/未启用/多挂 = null，用于判断任务成员是否本基地人员） */
    public Long resolveOwnBaseIdByDept(Long deptId) {
        if (deptId == null) {
            return null;
        }
        List<BaseRow> allBases = baseRefMapper.allBases();
        List<BaseRow> hits = walkAncestorsForBases(deptId, deptMap(), baseByDeptMap(allBases));
        if (hits.size() != 1 || !hits.get(0).operatingEnabled()) {
            return null;
        }
        return hits.get(0).id();
    }

    private BaseAccessScope resolveNonAdminScope(long userId, Long ownBaseId, Set<Long> enabledIds) {
        BaseUserScopeEntity cfg = userScopeMapper.selectOne(Wrappers.<BaseUserScopeEntity>lambdaQuery()
                .eq(BaseUserScopeEntity::getUserId, userId)
                .last("limit 1"));
        String mode = cfg == null ? BaseOperatingConstants.SCOPE_DEFAULT : cfg.getScopeMode();
        if (BaseOperatingConstants.SCOPE_ALL.equals(mode)) {
            return new BaseAccessScope(mode, true, ownBaseId, enabledIds);
        }
        if (BaseOperatingConstants.SCOPE_SPECIFIED.equals(mode)) {
            Set<Long> granted = loadSpecifiedBaseIds(userId, enabledIds);
            return new BaseAccessScope(mode, false, ownBaseId, granted);
        }
        Set<Long> ownSet = ownBaseId != null ? Set.of(ownBaseId) : Set.of();
        return new BaseAccessScope(BaseOperatingConstants.SCOPE_DEFAULT, false, ownBaseId, ownSet);
    }

    private Set<Long> loadSpecifiedBaseIds(long userId, Set<Long> enabledIds) {
        Set<Long> out = new LinkedHashSet<>();
        for (BaseUserScopeItemEntity item : userScopeItemMapper.selectList(
                Wrappers.<BaseUserScopeItemEntity>lambdaQuery()
                        .eq(BaseUserScopeItemEntity::getUserId, userId))) {
            if (item.getBaseId() != null && enabledIds.contains(item.getBaseId())) {
                out.add(item.getBaseId());
            }
        }
        return Collections.unmodifiableSet(out);
    }

    private Long resolveOwnBaseId(Long userId, List<BaseRow> allBases) {
        if (userId == null) {
            return null;
        }
        EmpRow emp = findActiveEmployeeByUserId(userId);
        if (emp == null || emp.departmentId() == null) {
            return null;
        }
        Map<Long, DeptRow> deptById = deptMap();
        Map<Long, BaseRow> baseByDept = baseByDeptMap(allBases);
        List<BaseRow> hits = walkAncestorsForBases(emp.departmentId(), deptById, baseByDept);
        if (hits.size() != 1 || !hits.get(0).operatingEnabled()) {
            return null;
        }
        return hits.get(0).id();
    }

    private EmpRow findActiveEmployeeByUserId(long userId) {
        for (EmpRow row : empRefMapper.allEmployees()) {
            if (Long.valueOf(userId).equals(row.sysUserId()) && isOnDuty(row.workStatus())) {
                return row;
            }
        }
        return null;
    }

    private static boolean isOnDuty(int workStatus) {
        return workStatus >= BaseOperatingConstants.EMPLOYEE_ON_DUTY_MIN
                && workStatus <= BaseOperatingConstants.EMPLOYEE_ON_DUTY_MAX;
    }

    private List<BaseRow> walkAncestorsForBases(long startDeptId, Map<Long, DeptRow> deptById,
            Map<Long, BaseRow> baseByDept) {
        List<BaseRow> hits = new ArrayList<>();
        Set<Long> walked = new HashSet<>();
        DeptRow cursor = deptById.get(startDeptId);
        while (cursor != null && walked.add(cursor.id())) {
            BaseRow hit = baseByDept.get(cursor.id());
            if (hit != null) {
                hits.add(hit);
            }
            cursor = cursor.parentId() == null ? null : deptById.get(cursor.parentId());
        }
        return hits;
    }

    private BaseRow findBase(long baseId) {
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.id() == baseId) {
                return row;
            }
        }
        return null;
    }

    private static Set<Long> enabledBaseIds(List<BaseRow> allBases) {
        Set<Long> ids = new LinkedHashSet<>();
        for (BaseRow row : allBases) {
            if (row.operatingEnabled()) {
                ids.add(row.id());
            }
        }
        return Collections.unmodifiableSet(ids);
    }

    private Map<Long, DeptRow> deptMap() {
        Map<Long, DeptRow> map = new LinkedHashMap<>();
        for (DeptRow row : orgRefMapper.allDepartments()) {
            map.put(row.id(), row);
        }
        return map;
    }

    private static Map<Long, BaseRow> baseByDeptMap(List<BaseRow> allBases) {
        Map<Long, BaseRow> map = new LinkedHashMap<>();
        for (BaseRow row : allBases) {
            if (row.deptId() != null) {
                map.put(row.deptId(), row);
            }
        }
        return map;
    }
}
