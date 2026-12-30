package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalanceView;
import com.jc.oa.hros.attendance.dto.AttendanceLeaveBalancesView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceBaseRefMapper.UserRow;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.service.support.AttendanceLeaveBalanceFilterSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlySealViewSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlySealViewSupport.SealedEmployee;
import com.jc.oa.hros.attendance.service.support.AttendanceQueryPageSupport;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 总部月报与假期余额表头筛选、排序与交叉分面读服务。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceMonthlyFilterQueryService {

    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendanceBaseRefMapper baseRefMapper;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceMonthlySealViewSupport sealViewSupport;
    private final AttendanceLeaveBalanceQueryService balanceQueryService;
    private final OrgDataScopeService dataScope;
    private final AttendanceFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 月报表分页。 */
    public PageView<AttendanceMonthlyView> monthlyPage(String year, String month,
            String employeeId, String departmentId, String groupId, Boolean hasException,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        Page<AttendanceMonthlyEntity> paging = PageSupport.of(page, size);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.hqMonthlies(visible);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_MONTHLIES, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = monthlyBasePredicates(
                year, month, employeeId, departmentId, groupId, hasException, visible, baseParams);
        if (basePredicates == null) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "m.id",
                AttendanceFilterRegistry.HQ_MONTHLY_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.MONTHLY_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceMonthlyEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), monthlyMapper.selectBatchIds(idPage.rows()), AttendanceMonthlyEntity::getId);
        Map<Long, String> names = employeeNames();
        Map<Long, String> userNames = userNames();
        Map<Long, SealedEmployee> seals = sealViewSupport.sealsOf(records).stream().collect(
                Collectors.toMap(SealedEmployee::employeeId, s -> s, (a, b) -> a));
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), records.stream()
                .map(m -> {
                    SealedEmployee seal = seals.get(m.getEmployeeId());
                    return AttendanceMapping.monthlyView(m, names.get(m.getEmployeeId()),
                            seal != null && seal.sealed(), seal == null ? null : seal.sealedAt(),
                            userNames.get(m.getConfirmedBy()));
                }).toList());
    }

    /** 月报表交叉分面。 */
    public TableFacetResult monthlyFacets(String year, String month, String employeeId,
            String departmentId, String groupId, Boolean hasException, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.hqMonthlies(visible);
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_MONTHLIES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_MONTHLIES, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = monthlyBasePredicates(
                year, month, employeeId, departmentId, groupId, hasException, visible, baseParams);
        if (basePredicates == null) {
            return new TableFacetResult(List.of(), 0, false);
        }
        return tableFilterGate.queryFacets(AttendanceConstants.KEY_MONTHLIES, registry, parsed,
                facetCol, facetKw, limit, AttendanceFilterRegistry.HQ_MONTHLY_FROM, basePredicates, baseParams);
    }

    /** 假期余额查询。 */
    public AttendanceLeaveBalancesView balances(String year, String employeeId,
            String employeeIds, String departmentId, String colFilters, String sortKey, String sortDir) {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.leaveBalances(visible);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_LEAVE_BALANCES, registry, colFilters, sortKey, sortDir);
        List<AttendanceLeaveBalanceView> rows = balanceQueryService.scopedBalanceRows(
                year, employeeId, employeeIds, departmentId, visible);
        return rows.isEmpty() ? new AttendanceLeaveBalancesView(List.of())
                : new AttendanceLeaveBalancesView(AttendanceLeaveBalanceFilterSupport.filterAndSort(rows, parsed));
    }

    /** 假期余额交叉分面。 */
    public TableFacetResult balanceFacets(String year, String employeeId, String employeeIds,
            String departmentId, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.leaveBalances(visible);
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_LEAVE_BALANCES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_LEAVE_BALANCES, registry, colFilters, sortKey, sortDir);
        List<AttendanceLeaveBalanceView> rows = balanceQueryService.scopedBalanceRows(
                year, employeeId, employeeIds, departmentId, visible);
        return rows.isEmpty() ? new TableFacetResult(List.of(), 0, false)
                : AttendanceLeaveBalanceFilterSupport.computeFacets(rows, parsed, facetCol, facetKw, limit);
    }

    private List<String> monthlyBasePredicates(String year, String month, String employeeId,
            String departmentId, String groupId, Boolean hasException, Set<Long> visible,
            Map<String, Object> baseParams) {
        Long yearV = parseInRange(year, AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
        Long monthV = parseInRange(month, AttendanceConstants.MONTH_MIN, AttendanceConstants.MONTH_MAX);
        Long empV = OrgIdUtils.parseOrNull(employeeId);
        Long deptId = OrgIdUtils.parseOrNull(departmentId);
        List<Long> deptScope = deptId == null ? null : employeeSource.activeEmployees().stream()
                .filter(r -> deptId.equals(r.departmentId())).map(EmployeeRow::employeeId).toList();
        Long grpId = OrgIdUtils.parseOrNull(groupId);
        List<Long> groupScope = grpId == null ? null : memberMapper.employeeIdsOfGroup(grpId);
        if (scopeExcludes(deptScope, empV) || scopeExcludes(groupScope, empV)
                || (visible != null && visible.isEmpty())) {
            return null;
        }
        return AttendanceQueryPageSupport.hqMonthlyPredicates(
                yearV, monthV, empV, deptScope, groupScope, visible, hasException, baseParams);
    }

    private static Long parseInRange(String raw, int min, int max) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return (v == null || v < min || v > max) ? null : v;
    }

    private static boolean scopeExcludes(List<Long> scope, Long empId) {
        return scope != null && (scope.isEmpty() || (empId != null && !scope.contains(empId)));
    }

    private Map<Long, String> employeeNames() {
        return employeeSource.activeEmployees().stream().collect(
                Collectors.toMap(EmployeeRow::employeeId, EmployeeRow::empName, (a, b) -> a));
    }

    private Map<Long, String> userNames() {
        return baseRefMapper.allUsers().stream().collect(Collectors.toMap(UserRow::id,
                u -> OaTexts.hasText(u.nickname()) ? u.nickname() : OaTexts.text(u.username()), (a, b) -> a));
    }
}
