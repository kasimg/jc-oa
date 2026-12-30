package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollArchiveGridReadResult.GridRow;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTemplateMapper;
import com.jc.oa.hros.payroll.service.PayrollArchiveGridQueryService.GridPage;
import com.jc.oa.hros.payroll.service.support.PayrollEmployeeFilterRegistry;
import com.jc.oa.hros.payroll.service.support.PayrollTableSqlSupport;
import com.jc.oa.hros.payroll.service.support.PayrollTemplateItemSupport;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 薪资档案基准值表格表头筛选、排序与交叉分面查询服务。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollArchiveGridTableQueryService {

    private final PayrollEmployeeFilterRegistry registry;
    private final TableFilterGate gate;
    private final PayrollQueryService queryService;
    private final PayrollArchiveGridQueryService gridQueryService;
    private final PayrollArchiveGridValidator gridValidator;
    private final PayrollZoneValidator zoneValidator;
    private final OrgDataScopeService dataScope;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollItemMapper itemMapper;
    private final PayrollTemplateMapper templateMapper;

    /** 薪资档案基准值表格 (分页 + 动态列 + 锁定月 + 同口径全量 CSV)。 */
    public GridPage archiveGrid(String readKey, Long groupId, Integer year, Integer month,
            String keyword, Long departmentId, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        PayrollGroupEntity group = requireValidGroup(groupId);
        YearMonth ym = gridValidator.requirePeriod(year, month);
        List<PayrollItemEntity> items = gridItems(group.getTemplateId());
        TableFilterRegistry reg = registry.archiveGrid(items);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            var p = PageSupport.<GridRow>of(page, size);
            return new GridPage(PageView.of(0, p.getCurrent(), p.getSize(), List.of()),
                    PayrollArchiveGridQueryService.columnsOf(items),
                    gridQueryService.monthLocked(group, ym),
                    PayrollArchiveGridQueryService.csvText(items, List.of()));
        }
        Map<String, Object> params = new LinkedHashMap<>();
        String fromSql = archiveGridFrom(ym.atDay(1), params);
        List<String> basePreds = archiveGridPredicates(
                group.getAttGroupId(), keyword, departmentId, visible, params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "gm.employee_id", fromSql,
                basePreds, params, "gm.id ASC", page, size);
        List<Long> allIds = gate.queryAllIds(reg, parsed, "gm.employee_id", fromSql,
                basePreds, params, "gm.id ASC");
        List<GridRow> allRows = buildGridRows(allIds, items, ym);
        Map<Long, GridRow> byId = allRows.stream().collect(
                Collectors.toMap(GridRow::employeeId, r -> r, (a, b) -> a));
        List<GridRow> pageRows = TableFilterOrderSupport.orderedByIds(idPage.rows(), byId);
        return new GridPage(PageView.of(idPage.total(), idPage.page(), idPage.size(), pageRows),
                PayrollArchiveGridQueryService.columnsOf(items),
                gridQueryService.monthLocked(group, ym),
                PayrollArchiveGridQueryService.csvText(items, allRows));
    }

    /** 薪资档案基准值表格列交叉分面。 */
    public TableFacetResult archiveGridFacets(String readKey, Long groupId, Integer year, Integer month,
            String keyword, Long departmentId, String colFilters, String facetCol,
            String facetKw, Integer limit) {
        PayrollGroupEntity group = requireValidGroup(groupId);
        YearMonth ym = gridValidator.requirePeriod(year, month);
        List<PayrollItemEntity> items = gridItems(group.getTemplateId());
        TableFilterRegistry reg = registry.archiveGrid(items);
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                archiveGridFrom(ym.atDay(1), params),
                archiveGridPredicates(group.getAttGroupId(), keyword, departmentId, visible, params),
                params);
    }

    private Set<Long> visibleEmployeeIds() {
        return PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
    }

    private PayrollGroupEntity requireValidGroup(Long groupId) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(queryService.findGroupOrNull(groupId));
        zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
        return group;
    }

    private String archiveGridFrom(LocalDate monthStart, Map<String, Object> params) {
        params.put("base_month_start", monthStart);
        String za = PayrollTableSqlSupport.zoneConditionSql("a", params);
        return "hros_att_group_member gm"
                + " JOIN hros_att_group g ON g.id = gm.group_id AND g.deleted = false"
                + " JOIN hros_employee e ON e.id = gm.employee_id AND e.deleted = false"
                + " AND e.work_status <> " + PayrollConstants.EMPLOYEE_STATUS_LEFT
                + " LEFT JOIN LATERAL (SELECT a.item_values FROM hros_sal_archive a"
                + " WHERE a.employee_id = e.id AND a.deleted = false AND " + za
                + " ORDER BY (a.enable_date <= :base_month_start) DESC,"
                + " CASE WHEN a.enable_date <= :base_month_start THEN a.enable_date END DESC NULLS LAST,"
                + " CASE WHEN a.enable_date <= :base_month_start THEN a.id END DESC NULLS LAST,"
                + " a.enable_date ASC, a.id ASC LIMIT 1) eff ON true";
    }

    private List<String> archiveGridPredicates(Long attGroupId, String keyword, Long departmentId,
            Set<Long> visible, Map<String, Object> params) {
        List<String> preds = new ArrayList<>();
        preds.add("gm.deleted = false");
        PayrollTableSqlSupport.appendEq("gm.group_id", attGroupId, "base_att_group_id", preds, params);
        PayrollTableSqlSupport.appendVisibleEmployees("gm.employee_id", visible, preds, params);
        PayrollTableSqlSupport.appendLike("e.emp_name", keyword, "base_kw", preds, params);
        PayrollTableSqlSupport.appendEq("e.department_id", departmentId, "base_dept_id", preds, params);
        return preds;
    }

    private List<GridRow> buildGridRows(List<Long> empIds, List<PayrollItemEntity> items, YearMonth ym) {
        if (empIds.isEmpty()) {
            return List.of();
        }
        Map<Long, EmployeeRow> employees = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, e -> e, (a, b) -> a));
        Map<Long, List<PayrollArchiveEntity>> versions = archiveMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                                .in(PayrollArchiveEntity::getEmployeeId, empIds)
                                .orderByAsc(PayrollArchiveEntity::getEnableDate)
                                .orderByAsc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollArchiveEntity::getEmployeeId));
        LocalDate monthStart = ym.atDay(1);
        List<GridRow> out = new ArrayList<>(empIds.size());
        for (Long empId : empIds) {
            EmployeeRow emp = employees.get(empId);
            if (emp != null) {
                PayrollArchiveEntity picked = PayrollArchiveGridQueryService.pickVersion(
                        versions.getOrDefault(empId, List.of()), monthStart);
                out.add(new GridRow(empId, OaTexts.text(emp.empName()),
                        PayrollArchiveGridQueryService.cellsOf(items, picked)));
            }
        }
        return out;
    }

    private List<PayrollItemEntity> gridItems(Long templateId) {
        return PayrollTemplateItemSupport.enabledItems(templateId, templateMapper, itemMapper,
                PayrollArchiveGridQueryService::isBaseValueItem);
    }
}
