package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.BaseOperatingErrorCode;
import com.jc.oa.baseoperating.entity.BaseUserScopeEntity;
import com.jc.oa.baseoperating.entity.BaseUserScopeItemEntity;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.EmpRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingEmpRefMapper.PositionRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingOrgRefMapper.DeptRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingUserRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingUserRefMapper.UserRow;
import com.jc.oa.baseoperating.mapper.BaseUserScopeItemMapper;
import com.jc.oa.baseoperating.mapper.BaseUserScopeMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseOptionView;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseRosterRowView;
import com.jc.oa.baseoperating.mapping.BaseOperatingMapping.BaseUserScopeView;
import com.jc.oa.common.base.OaTexts;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营读查询服务（基地切换器 / 实时基地花名册 / 账号基地访问范围配置视图）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingQueryService {

    private final BaseAccessScopeService accessScope;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final BaseOperatingOrgRefMapper orgRefMapper;
    private final BaseOperatingEmpRefMapper empRefMapper;
    private final BaseOperatingUserRefMapper userRefMapper;
    private final BaseUserScopeMapper userScopeMapper;
    private final BaseUserScopeItemMapper userScopeItemMapper;

    /** 当前账号可见且已启用基地经营核算的基地列表 */
    public List<BaseOptionView> bases() {
        accessScope.requireAnyPoint(BaseOperatingConstants.ALL_OPERATING_POINTS);
        Set<Long> visible = accessScope.visibleBaseIds();
        if (visible.isEmpty()) {
            return List.of();
        }
        return baseRefMapper.allBases().stream()
                .filter(b -> b.operatingEnabled() && visible.contains(b.id()))
                .map(BaseOperatingMapping::baseOption)
                .toList();
    }

    /** 实时基地人员花名册（直接取绑定组织节点及下级部门在职人员，严禁含逐人工资字段） */
    public List<BaseRosterRowView> roster(Long baseId, String kw) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_VIEW);
        long verifiedBaseId = accessScope.requireBaseAccess(baseId);
        BaseRow base = findBase(verifiedBaseId);
        if (base == null || base.deptId() == null) {
            return List.of();
        }
        Map<Long, DeptRow> deptById = deptMap();
        Set<Long> subtree = collectSubtree(base.deptId(), deptById);
        if (subtree.isEmpty()) {
            return List.of();
        }
        Map<Long, String> positionNames = positionNameMap();
        String needle = normalizeKw(kw);
        List<BaseRosterRowView> out = new ArrayList<>();
        for (EmpRow emp : empRefMapper.allEmployees()) {
            if (!isEligibleRosterEmployee(emp, subtree)) {
                continue;
            }
            String deptName = deptNameOf(deptById, emp.departmentId());
            String posName = posNameOf(positionNames, emp.positionId());
            BaseRosterRowView view = BaseOperatingMapping.rosterRow(emp, deptName, posName);
            if (matchesKeyword(view, needle)) {
                out.add(view);
            }
        }
        return out;
    }

    /** 账号基地访问范围配置视图（系统账号授权抽屉消费） */
    public BaseUserScopeView userScope(long userId) {
        accessScope.requireAnyPoint(BaseOperatingConstants.POINT_SYSADMIN_DATASCOPE);
        UserRow user = BaseOperatingErrorCode.USER_NOT_FOUND.require(userRefMapper.findById(userId));
        List<BaseOptionView> allBases = baseRefMapper.allBases().stream()
                .filter(BaseRow::operatingEnabled)
                .map(BaseOperatingMapping::baseOption)
                .toList();
        Long ownBaseId = accessScope.resolveOwnBaseId(userId);
        String ownBaseName = resolveBaseName(ownBaseId, allBases);
        BaseUserScopeEntity cfg = userScopeMapper.selectOne(Wrappers.<BaseUserScopeEntity>lambdaQuery()
                .eq(BaseUserScopeEntity::getUserId, userId)
                .last("limit 1"));
        String mode = cfg == null ? BaseOperatingConstants.SCOPE_DEFAULT : cfg.getScopeMode();
        List<Long> baseIds = BaseOperatingConstants.SCOPE_SPECIFIED.equals(mode)
                ? loadItemIds(userId) : List.of();
        return new BaseUserScopeView(user.id(), OaTexts.text(user.username()),
                OaTexts.text(user.nickname()), ownBaseId, ownBaseName, mode, baseIds, allBases);
    }

    private List<Long> loadItemIds(long userId) {
        return userScopeItemMapper.selectList(Wrappers.<BaseUserScopeItemEntity>lambdaQuery()
                        .eq(BaseUserScopeItemEntity::getUserId, userId)).stream()
                .map(BaseUserScopeItemEntity::getBaseId)
                .toList();
    }

    private static String resolveBaseName(Long baseId, List<BaseOptionView> bases) {
        if (baseId == null) {
            return "";
        }
        for (BaseOptionView base : bases) {
            if (base.id() == baseId) {
                return base.baseName();
            }
        }
        return "";
    }

    private BaseRow findBase(long baseId) {
        for (BaseRow row : baseRefMapper.allBases()) {
            if (row.id() == baseId) {
                return row;
            }
        }
        return null;
    }

    private Map<Long, DeptRow> deptMap() {
        Map<Long, DeptRow> map = new LinkedHashMap<>();
        for (DeptRow row : orgRefMapper.allDepartments()) {
            map.put(row.id(), row);
        }
        return map;
    }

    private Map<Long, String> positionNameMap() {
        Map<Long, String> map = new LinkedHashMap<>();
        for (PositionRow row : empRefMapper.allPositions()) {
            map.put(row.id(), OaTexts.text(row.name()));
        }
        return map;
    }

    private static Set<Long> collectSubtree(long rootId, Map<Long, DeptRow> deptById) {
        if (!deptById.containsKey(rootId)) {
            return Set.of();
        }
        Map<Long, List<Long>> children = new LinkedHashMap<>();
        for (DeptRow row : deptById.values()) {
            if (row.parentId() != null) {
                children.computeIfAbsent(row.parentId(), k -> new ArrayList<>()).add(row.id());
            }
        }
        Set<Long> visited = new HashSet<>();
        Deque<Long> queue = new ArrayDeque<>();
        queue.add(rootId);
        while (!queue.isEmpty()) {
            Long id = queue.poll();
            if (visited.add(id)) {
                queue.addAll(children.getOrDefault(id, List.of()));
            }
        }
        return visited;
    }

    private static boolean isEligibleRosterEmployee(EmpRow emp, Set<Long> subtree) {
        return emp.departmentId() != null
                && subtree.contains(emp.departmentId())
                && emp.workStatus() >= BaseOperatingConstants.EMPLOYEE_ON_DUTY_MIN
                && emp.workStatus() <= BaseOperatingConstants.EMPLOYEE_ON_DUTY_MAX;
    }

    private static String deptNameOf(Map<Long, DeptRow> deptById, Long deptId) {
        DeptRow row = deptId == null ? null : deptById.get(deptId);
        return row == null ? "" : OaTexts.text(row.name());
    }

    private static String posNameOf(Map<Long, String> positions, Long positionId) {
        return positionId == null ? "" : OaTexts.text(positions.get(positionId));
    }

    private static String normalizeKw(String kw) {
        String trimmed = OaTexts.blankToNull(OaTexts.trim(kw));
        return trimmed == null ? null : trimmed.toLowerCase(Locale.ROOT);
    }

    private static boolean matchesKeyword(BaseRosterRowView row, String needle) {
        if (needle == null) {
            return true;
        }
        return containsLower(row.empNo(), needle)
                || containsLower(row.empName(), needle)
                || containsLower(row.deptName(), needle)
                || containsLower(row.positionName(), needle);
    }

    private static boolean containsLower(String value, String needle) {
        return value != null && value.toLowerCase(Locale.ROOT).contains(needle);
    }
}
