package com.jc.oa.report.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.report.ReportConstants;
import com.jc.oa.report.dto.WorkReportAccessView;
import com.jc.oa.report.dto.WorkReportRowView;
import com.jc.oa.report.entity.WorkReportEntity;
import com.jc.oa.report.mapper.ReportEmployeeRefMapper;
import com.jc.oa.report.mapper.WorkReportMapper;
import com.jc.oa.report.mapping.ReportMapping;
import com.jc.oa.report.service.support.ReportDeptScopeSupport;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 工作汇报部门/全员分页与交叉分面读服务 (共享同一部门子树可见范围谓词)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class WorkReportPagedQueryService {

    /** 部门筛选解析结果哨兵: 非法/不可见部门 id 统一折空页 (不泄漏部门是否存在) */
    private static final Set<Long> INVALID_FILTER = Set.of(Long.MIN_VALUE);

    private final WorkReportMapper workReportMapper;
    private final ReportEmployeeRefMapper employeeRefMapper;
    private final WorkReportAdminValidator adminValidator;
    private final WorkReportFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    private record DeptLookup(List<ReportEmployeeRefMapper.DeptRow> depts,
            List<ReportEmployeeRefMapper.ReporterDeptRow> reporters, Set<Long> deptIds) {
    }

    private record PagedScope(boolean empty, Set<Long> filterUserIds,
            WorkReportAdminValidator.DateRange range, DeptLookup lookup) {
    }

    /** 部门/全员汇报分页查询。 */
    public PageView<WorkReportRowView> page(String view, WorkReportAccessView access,
            String startDate, String endDate, String keyword, String departmentId,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.registry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ReportConstants.READ_KEY, registry, colFilters, sortKey, sortDir);
        PagedScope scope = resolvePagedScope(view, access, startDate, endDate, departmentId);
        Page<WorkReportEntity> paging = PageSupport.of(page, size);
        if (scope.empty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = WorkReportSqlSupport.buildBasePredicates(
                scope.filterUserIds(), scope.range(), keyword, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, "wr.id", WorkReportSqlSupport.FROM_SQL,
                basePredicates, baseParams, WorkReportSqlSupport.DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                ReportMapping.rows(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), workReportMapper.selectBatchIds(idPage.rows()),
                        WorkReportEntity::getId), deptNamesOf(scope.lookup())));
    }

    /** 部门/全员汇报列交叉分面懒加载聚合。 */
    public TableFacetResult facets(String view, WorkReportAccessView access,
            String startDate, String endDate, String keyword, String departmentId,
            String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        adminValidator.assertPagedTab(view);
        TableFilterRegistry registry = filterRegistry.registry();
        tableFilterGate.validateFacetCol(ReportConstants.READ_KEY, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ReportConstants.READ_KEY, registry, colFilters, sortKey, sortDir);
        PagedScope scope = resolvePagedScope(view, access, startDate, endDate, departmentId);
        if (scope.empty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = WorkReportSqlSupport.buildBasePredicates(
                scope.filterUserIds(), scope.range(), keyword, baseParams);
        return tableFilterGate.queryFacets(
                ReportConstants.READ_KEY, registry, parsed, facetCol, facetKw, limit,
                WorkReportSqlSupport.FROM_SQL, basePredicates, baseParams);
    }

    private PagedScope resolvePagedScope(String view, WorkReportAccessView access,
            String startDate, String endDate, String departmentId) {
        if (ReportConstants.TAB_DEPT.equals(view)) {
            adminValidator.assertDeptViewAllowed();
        } else {
            adminValidator.assertViewAllAllowed();
        }
        WorkReportAdminValidator.DateRange range = adminValidator.dateRange(startDate, endDate);
        DeptLookup lookup = deptLookup();
        Set<Long> visibleDeptIds = resolveVisibleDeptIds(view, access, lookup);
        if (visibleDeptIds != null && visibleDeptIds.isEmpty()) {
            return new PagedScope(true, Set.of(), range, lookup);
        }
        Set<Long> filterUserIds = scopedUserIds(lookup, visibleDeptIds, departmentId);
        if (filterUserIds == INVALID_FILTER || (filterUserIds != null && filterUserIds.isEmpty())) {
            return new PagedScope(true, Set.of(), range, lookup);
        }
        return new PagedScope(false, filterUserIds, range, lookup);
    }

    private static Set<Long> resolveVisibleDeptIds(String view, WorkReportAccessView access,
            DeptLookup lookup) {
        if (!ReportConstants.TAB_DEPT.equals(view) || access.deptAll()) {
            return null;
        }
        Set<Long> roots = ReportDeptScopeSupport.parseRootIds(access.deptIds());
        roots.retainAll(lookup.deptIds());
        return ReportDeptScopeSupport.subtreeDeptIds(lookup.depts(), roots);
    }

    private Set<Long> scopedUserIds(DeptLookup lookup, Set<Long> baseScope, String departmentId) {
        String raw = OaTexts.trim(departmentId);
        if (raw.isEmpty()) {
            if (baseScope == null) {
                return null;
            }
            return ReportDeptScopeSupport.reporterUserIdsInDepts(lookup.reporters(),
                    ReportDeptScopeSupport.subtreeDeptIds(lookup.depts(), baseScope));
        }
        Long deptId = ReportDeptScopeSupport.parseDeptId(raw);
        if (deptId == null || !lookup.deptIds().contains(deptId)
                || (baseScope != null && !baseScope.contains(deptId))) {
            return INVALID_FILTER;
        }
        Set<Long> scopedDepts = ReportDeptScopeSupport.subtreeDeptIds(
                lookup.depts(), List.of(deptId));
        return ReportDeptScopeSupport.reporterUserIdsInDepts(lookup.reporters(), scopedDepts);
    }

    private DeptLookup deptLookup() {
        List<ReportEmployeeRefMapper.DeptRow> depts = employeeRefMapper.allDepartments();
        List<ReportEmployeeRefMapper.ReporterDeptRow> reporters = employeeRefMapper.reporterDepts();
        Set<Long> deptIds = new HashSet<>();
        for (ReportEmployeeRefMapper.DeptRow row : depts) {
            deptIds.add(row.id());
        }
        return new DeptLookup(depts, reporters, deptIds);
    }

    private static Map<Long, String> deptNamesOf(DeptLookup lookup) {
        Map<Long, String> names = new LinkedHashMap<>();
        for (ReportEmployeeRefMapper.DeptRow row : lookup.depts()) {
            names.put(row.id(), OaTexts.text(row.name()));
        }
        Map<Long, String> out = new LinkedHashMap<>();
        for (ReportEmployeeRefMapper.ReporterDeptRow row : lookup.reporters()) {
            String name = row.departmentId() == null ? null : names.get(row.departmentId());
            if (name != null) {
                out.put(row.sysUserId(), name);
            }
        }
        return out;
    }
}
