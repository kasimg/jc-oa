package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyGridRowView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyRowView;
import com.jc.oa.hros.payroll.dto.PayrollTableQueryParams;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttMonthlyRow;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.mapping.PayrollGridMapping;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollEmployeeFilterRegistry;
import com.jc.oa.hros.payroll.service.support.PayrollTableSqlSupport;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 月度计薪单与整表网格表头筛选、排序与交叉分面查询服务 (共享区隔离与组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollMonthlyTableQueryService {

    private static final String MONTHLIES_FROM = "hros_sal_monthly m"
            + " LEFT JOIN hros_employee e ON e.id = m.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_sal_group g ON g.id = m.group_id AND g.deleted = false"
            + " LEFT JOIN hros_att_group ag ON ag.id = g.att_group_id AND ag.deleted = false";
    private static final String GRID_FROM = "hros_sal_monthly m"
            + " LEFT JOIN hros_employee e ON e.id = m.employee_id AND e.deleted = false";

    private final PayrollEmployeeFilterRegistry registry;
    private final TableFilterGate gate;
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollAttendanceRefMapper attendanceRefMapper;
    private final PayrollQueryService queryService;
    private final OrgDataScopeService dataScope;

    /** 月度计薪单分页 (兼容原有筛选 + 表头筛选/排序)。 */
    public PageView<PayrollMonthlyRowView> monthlies(String readKey, PayrollTableQueryParams query,
            long page, long size) {
        TableFilterRegistry reg = registry.monthlies(groupLabels());
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg,
                query.colFilters(), query.sortKey(), query.sortDir());
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            return emptyPage(page, size);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = monthliesPredicates(query, visible, params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "m.id", MONTHLIES_FROM,
                basePreds, params, "m.id DESC", page, size);
        List<PayrollMonthlyEntity> ordered = TableFilterOrderSupport.orderedByIds(idPage.rows(),
                idPage.rows().isEmpty() ? List.of() : monthlyMapper.selectBatchIds(idPage.rows()),
                PayrollMonthlyEntity::getId);
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), mapMonthlyRows(ordered));
    }

    /** 按表头筛选与排序返回全量月度计薪单主键 ID (供月表导出与列表同口径对齐)。 */
    List<Long> filteredMonthlyIds(String readKey, Long groupId, Integer year, Integer month,
            String keyword, String colFilters, String sortKey, String sortDir) {
        PayrollTableQueryParams query = new PayrollTableQueryParams(
                keyword,
                groupId == null ? null : String.valueOf(groupId),
                year == null ? null : String.valueOf(year),
                month == null ? null : String.valueOf(month),
                null, null, null, colFilters, sortKey, sortDir);
        TableFilterRegistry reg = registry.monthlies(groupLabels());
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = monthliesPredicates(query, visible, params);
        return gate.queryAllIds(reg, parsed, "m.id", MONTHLIES_FROM,
                basePreds, params, "m.employee_id ASC");
    }

    /** 月度计薪单列交叉分面。 */
    public TableFacetResult monthliesFacets(String readKey, PayrollTableQueryParams query,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.monthlies(groupLabels());
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, query.colFilters(), null, null);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = monthliesPredicates(query, visible, params);
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                MONTHLIES_FROM, basePreds, params);
    }

    /** 月度计薪整表网格 (兼容表头筛选与排序)。 */
    public List<PayrollMonthlyGridRowView> monthlyGrid(String readKey, Long groupId, Integer year,
            Integer month, String colFilters, String sortKey, String sortDir) {
        TableFilterRegistry reg = registry.monthlyGrid(queryService.allItems());
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Set<Long> visible = visibleEmployeeIds();
        if (groupId == null || year == null || month == null || (visible != null && visible.isEmpty())) {
            return List.of();
        }
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = gridPredicates(groupId, year, month, visible, params);
        List<Long> ids = gate.queryAllIds(reg, parsed, "m.id", GRID_FROM,
                basePreds, params, "m.employee_id ASC");
        List<PayrollMonthlyEntity> ordered = TableFilterOrderSupport.orderedByIds(ids,
                ids.isEmpty() ? List.of() : monthlyMapper.selectBatchIds(ids), PayrollMonthlyEntity::getId);
        return mapGridRows(ordered);
    }

    /** 月度计薪整表网格列交叉分面。 */
    public TableFacetResult monthlyGridFacets(String readKey, Long groupId, Integer year, Integer month,
            String colFilters, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.monthlyGrid(queryService.allItems());
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Set<Long> visible = visibleEmployeeIds();
        if (groupId == null || year == null || month == null || (visible != null && visible.isEmpty())) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        List<String> basePreds = gridPredicates(groupId, year, month, visible, params);
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                GRID_FROM, basePreds, params);
    }

    private Set<Long> visibleEmployeeIds() {
        return PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
    }

    private List<String> monthliesPredicates(PayrollTableQueryParams query, Set<Long> visible,
            Map<String, Object> params) {
        List<String> preds = PayrollTableSqlSupport.baseZonePredicates("m", params);
        PayrollTableSqlSupport.appendVisibleEmployees("m.employee_id", visible, preds, params);
        PayrollTableSqlSupport.appendEq("m.group_id", OrgIdUtils.parseOrNull(query.groupId()),
                "base_group_id", preds, params);
        PayrollTableSqlSupport.appendEq("m.stat_year", PayrollTableSqlSupport.intOrNull(query.year()),
                "base_year", preds, params);
        PayrollTableSqlSupport.appendEq("m.stat_month", PayrollTableSqlSupport.intOrNull(query.month()),
                "base_month", preds, params);
        Integer st = PayrollTableSqlSupport.intOrNull(query.status());
        PayrollTableSqlSupport.appendEq("m.status",
                st != null && PayrollMonthlyStatusEnum.ofCode(st) != null ? st : null,
                "base_status", preds, params);
        PayrollTableSqlSupport.appendLike("e.emp_name", query.keyword(), "base_kw", preds, params);
        return preds;
    }

    private List<String> gridPredicates(Long groupId, Integer year, Integer month, Set<Long> visible,
            Map<String, Object> params) {
        List<String> preds = PayrollTableSqlSupport.baseZonePredicates("m", params);
        PayrollTableSqlSupport.appendVisibleEmployees("m.employee_id", visible, preds, params);
        PayrollTableSqlSupport.appendEq("m.group_id", groupId, "base_group_id", preds, params);
        PayrollTableSqlSupport.appendEq("m.stat_year", year, "base_year", preds, params);
        PayrollTableSqlSupport.appendEq("m.stat_month", month, "base_month", preds, params);
        return preds;
    }

    private Map<String, String> groupLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (PayrollAttendanceRefMapper.SalGroupAttNameRow row : attendanceRefMapper.attGroupNames(
                PayrollZoneSqlSupport.filterZone(), PayrollZoneSqlSupport.filterBaseId())) {
            out.put(String.valueOf(row.salGroupId()), OaTexts.text(row.name()));
        }
        return out;
    }

    private List<PayrollMonthlyRowView> mapMonthlyRows(List<PayrollMonthlyEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, String> empNames = employeeNames();
        Map<String, String> grpNames = groupLabels();
        Map<Long, Boolean> attFlags = attUnconfirmedFlags(rows);
        return rows.stream().map(m -> PayrollMapping.monthlyRow(m, empNames.get(m.getEmployeeId()),
                grpNames.get(String.valueOf(m.getGroupId())), attFlags.get(m.getId()))).toList();
    }

    private List<PayrollMonthlyGridRowView> mapGridRows(List<PayrollMonthlyEntity> rows) {
        if (rows.isEmpty()) {
            return List.of();
        }
        Map<Long, String> empNames = employeeNames();
        Set<Long> lockedBase = PayrollMapping.lockedBaseItemIds(queryService.allItems());
        return rows.stream().map(m -> PayrollGridMapping.monthlyGridRow(m,
                empNames.get(m.getEmployeeId()),
                PayrollCalcSupport.readColumns(m.getItemValues()).stream()
                        .map(c -> PayrollMapping.monthlyColumn(c, lockedBase)).toList())).toList();
    }

    private Map<Long, String> employeeNames() {
        return queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId,
                PayrollEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }

    private Map<Long, Boolean> attUnconfirmedFlags(List<PayrollMonthlyEntity> rows) {
        Map<Long, Boolean> flags = new LinkedHashMap<>();
        Map<String, List<PayrollMonthlyEntity>> byPeriod = rows.stream().collect(
                Collectors.groupingBy(r -> r.getStatYear() + "-" + r.getStatMonth()));
        for (List<PayrollMonthlyEntity> groupRows : byPeriod.values()) {
            PayrollMonthlyEntity sample = groupRows.get(0);
            Map<Long, AttMonthlyRow> attByEmp = attendanceRefMapper.monthlyRows(
                            sample.getStatYear(), sample.getStatMonth()).stream()
                    .collect(Collectors.toMap(AttMonthlyRow::employeeId, a -> a, (a, b) -> a));
            for (PayrollMonthlyEntity row : groupRows) {
                AttMonthlyRow att = attByEmp.get(row.getEmployeeId());
                flags.put(row.getId(), att != null && att.confirmStatus() == 0);
            }
        }
        return flags;
    }

    private static <T> PageView<T> emptyPage(long page, long size) {
        var paging = PageSupport.<T>of(page, size);
        return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
    }
}
