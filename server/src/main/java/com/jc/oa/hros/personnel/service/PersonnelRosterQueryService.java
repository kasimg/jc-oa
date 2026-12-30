package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelFieldConstants;
import com.jc.oa.hros.personnel.dto.PersonnelRosterFilterRequest;
import com.jc.oa.hros.personnel.dto.PersonnelRosterRowView;
import com.jc.oa.hros.personnel.dto.PersonnelRosterStatsView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.DepartmentRow;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper.PositionRow;
import com.jc.oa.hros.personnel.mapping.PersonnelRosterMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 花名册读服务: 27 键行形状 (字典列 {id,name} 包装)、tab 码筛选、表头筛选/排序/分面、员工统计卡。
 * 部门链/岗位名等维表一次投影后内存归并 (红线 D19b); 离职三列取该员工最近一张离职单。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelRosterQueryService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelRefMapper refMapper;
    private final OrgDataScopeService dataScope;
    private final PersonnelRosterFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 花名册分页 (type 缺省 = 在册 1/2/3; -2 放弃入职一期无数据, 直接空页) */
    public PageView<PersonnelRosterRowView> page(PersonnelRosterFilterRequest filter, long page,
            long size) {
        Page<PersonnelEmployeeEntity> paging = PageSupport.of(page, size);
        TableFilterRegistry registry = filterRegistry.registry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_EMPLOYEES, registry,
                filter.colFilters(), filter.sortKey(), filter.sortDir());
        ScopeResolution scope = resolveScope(filter);
        if (scope.empty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelRosterSqlSupport.buildBasePredicates(
                filter, scope.scopeIds(), baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, "e.id", PersonnelRosterSqlSupport.FROM_SQL,
                basePredicates, baseParams, PersonnelRosterSqlSupport.DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                rows(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), employeeMapper.selectBatchIds(idPage.rows()),
                        PersonnelEmployeeEntity::getId)));
    }

    /** 花名册交叉分面懒加载聚合 (跳过目标列自身条件, 共享行级数据范围与字段 ACL)。 */
    public TableFacetResult facets(PersonnelRosterFilterRequest filter, String facetCol,
            String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.registry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_EMPLOYEES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_EMPLOYEES, registry,
                filter.colFilters(), filter.sortKey(), filter.sortDir());
        ScopeResolution scope = resolveScope(filter);
        if (scope.empty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelRosterSqlSupport.buildBasePredicates(
                filter, scope.scopeIds(), baseParams);
        return tableFilterGate.queryFacets(
                PersonnelConstants.KEY_EMPLOYEES, registry, parsed, facetCol, facetKw, limit,
                PersonnelRosterSqlSupport.FROM_SQL, basePredicates, baseParams);
    }

    /** 花名册导出同口径取数 (共享顶栏/表头筛选、排序与组织数据范围)。 */
    public List<PersonnelEmployeeEntity> exportEntities(PersonnelRosterFilterRequest filter) {
        TableFilterRegistry registry = filterRegistry.registry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_EMPLOYEES, registry,
                filter.colFilters(), filter.sortKey(), filter.sortDir());
        ScopeResolution scope = resolveScope(filter);
        if (scope.empty()) {
            return List.of();
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelRosterSqlSupport.buildBasePredicates(
                filter, scope.scopeIds(), baseParams);
        List<Long> ids = tableFilterGate.queryAllIds(
                registry, parsed, "e.id", PersonnelRosterSqlSupport.FROM_SQL,
                basePredicates, baseParams, PersonnelRosterSqlSupport.DEFAULT_ORDER_BY);
        return ids.isEmpty() ? List.of() : TableFilterOrderSupport.orderedByIds(
                ids, employeeMapper.selectBatchIds(ids), PersonnelEmployeeEntity::getId);
    }

    /** 员工统计卡 (在册口径; 与 roster 缺省 tab 同口径, 同账号数据范围 —— 列表页头卡跟列表走,
     *  governance §12.2; 空集短路全 0) */
    public PersonnelRosterStatsView stats() {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new PersonnelRosterStatsView(0, 0, 0, 0, 0, 0, 0);
        }
        PersonnelEmployeeMapper.RosterStatsRow row = employeeMapper.rosterStats(visible);
        return new PersonnelRosterStatsView(row.onDuty(), row.fullTime(), row.intern(),
                row.other(), row.formal(), row.probation(), row.preLeave());
    }

    private ScopeResolution resolveScope(PersonnelRosterFilterRequest filter) {
        if (Integer.valueOf(PersonnelFieldConstants.TYPE_GIVE_UP).equals(filter.type())) {
            return new ScopeResolution(true, null);
        }
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new ScopeResolution(true, null);
        }
        List<Long> scopeIds = scopedEmployeeIds(filter);
        if (visible != null) {
            scopeIds = scopeIds == null ? new ArrayList<>(visible)
                    : intersect(scopeIds, new ArrayList<>(visible));
            if (scopeIds.isEmpty()) {
                return new ScopeResolution(true, null);
            }
        }
        return new ScopeResolution(false, scopeIds);
    }

    /** 学历/合同到期筛选命中的员工 id 集 (两者并存时取交集; null = 不启用该维筛选) */
    private List<Long> scopedEmployeeIds(PersonnelRosterFilterRequest filter) {
        List<Long> ids = null;
        if (filter.education() != null) {
            ids = employeeMapper.employeeIdsByEducation(filter.education().longValue());
        }
        if (filter.contractFrom() != null || filter.contractTo() != null) {
            List<Long> contractIds = refMapper.employeeIdsByContractEnd(
                    filter.contractFrom() == null
                            ? PersonnelConstants.DATE_RANGE_MIN : filter.contractFrom(),
                    filter.contractTo() == null
                            ? PersonnelConstants.DATE_RANGE_MAX : filter.contractTo());
            ids = ids == null ? contractIds : intersect(ids, contractIds);
        }
        return ids;
    }

    private static List<Long> intersect(List<Long> left, List<Long> right) {
        List<Long> out = new ArrayList<>(left);
        out.retainAll(new LinkedHashSet<>(right));
        return out;
    }

    /** 行集 → 27 键视图 (部门链/岗位/离职单一次归并; 高级搜索复用) */
    public List<PersonnelRosterRowView> rows(List<PersonnelEmployeeEntity> rows) {
        return PersonnelRosterMapping.rows(rows, departmentMap(), positionMap(), latestLeaves(rows));
    }

    private Map<Long, DepartmentRow> departmentMap() {
        Map<Long, DepartmentRow> out = new LinkedHashMap<>();
        for (DepartmentRow row : refMapper.departments()) {
            out.put(row.id(), row);
        }
        return out;
    }

    private Map<Long, PositionRow> positionMap() {
        Map<Long, PositionRow> out = new LinkedHashMap<>();
        for (PositionRow row : refMapper.positions()) {
            out.put(row.id(), row);
        }
        return out;
    }

    /** 页面员工 id → 最近一张离职单 (id 倒序, putIfAbsent 保首张) */
    private Map<Long, PersonnelLeaveEntity> latestLeaves(List<PersonnelEmployeeEntity> rows) {
        Map<Long, PersonnelLeaveEntity> out = new LinkedHashMap<>();
        if (rows.isEmpty()) {
            return out;
        }
        List<Long> ids = new ArrayList<>();
        for (PersonnelEmployeeEntity row : rows) {
            ids.add(row.getId());
        }
        List<PersonnelLeaveEntity> leaves = leaveMapper.selectList(
                Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .in(PersonnelLeaveEntity::getEmployeeId, ids)
                        .orderByDesc(PersonnelLeaveEntity::getId));
        for (PersonnelLeaveEntity leave : leaves) {
            out.putIfAbsent(leave.getEmployeeId(), leave);
        }
        return out;
    }

    private record ScopeResolution(boolean empty, List<Long> scopeIds) {
    }
}
