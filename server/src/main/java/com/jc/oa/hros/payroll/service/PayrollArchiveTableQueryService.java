package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollArchiveRowView;
import com.jc.oa.hros.payroll.dto.PayrollSettlementsReadResult;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollSettlementEntity;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.payroll.mapper.PayrollSettlementMapper;
import com.jc.oa.hros.payroll.mapping.PayrollMapping;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollEmployeeFilterRegistry;
import com.jc.oa.hros.payroll.service.support.PayrollTableSqlSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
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
 * 薪资档案台账与离职结算表头筛选、排序与交叉分面查询服务。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollArchiveTableQueryService {

    private static final String SETTLEMENTS_FROM = "hros_sal_settlement s"
            + " LEFT JOIN hros_employee e ON e.id = s.employee_id AND e.deleted = false";

    private final PayrollEmployeeFilterRegistry registry;
    private final TableFilterGate gate;
    private final PayrollQueryService queryService;
    private final OrgDataScopeService dataScope;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollSettlementMapper settlementMapper;

    /** 薪资档案分页。 */
    public PageView<PayrollArchiveRowView> archives(String readKey, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry reg = registry.archives();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            var p = PageSupport.<PayrollArchiveRowView>of(page, size);
            return PageView.of(0, p.getCurrent(), p.getSize(), List.of());
        }
        Map<String, Object> params = new LinkedHashMap<>();
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "e.id", archivesFrom(params),
                archivesPredicates(keyword, visible, params), params, "e.id ASC", page, size);
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), mapArchiveRows(idPage.rows()));
    }

    /** 薪资档案列分面。 */
    public TableFacetResult archivesFacets(String readKey, String keyword, String colFilters,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.archives();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                archivesFrom(params), archivesPredicates(keyword, visible, params), params);
    }

    /** 离职结算分页。 */
    public PayrollSettlementsReadResult.SettlementPageView settlements(String readKey, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry reg = registry.settlements();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            var p = PageSupport.of(page, size);
            return new PayrollSettlementsReadResult.SettlementPageView(0, p.getCurrent(), p.getSize(), List.of());
        }
        Map<String, Object> params = new LinkedHashMap<>();
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "s.id", SETTLEMENTS_FROM,
                settlementPredicates(keyword, visible, params), params, "s.id DESC", page, size);
        return new PayrollSettlementsReadResult.SettlementPageView(
                idPage.total(), idPage.page(), idPage.size(), mapSettlementRows(idPage.rows()));
    }

    /** 离职结算列分面。 */
    public TableFacetResult settlementsFacets(String readKey, String keyword, String colFilters,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = registry.settlements();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Set<Long> visible = visibleEmployeeIds();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                SETTLEMENTS_FROM, settlementPredicates(keyword, visible, params), params);
    }

    private Set<Long> visibleEmployeeIds() {
        return PayrollZoneHolder.isBase() ? null : dataScope.visibleEmployeeIdsOrNull();
    }

    private String archivesFrom(Map<String, Object> params) {
        params.put("base_today", OaTime.today());
        String z2 = PayrollTableSqlSupport.zoneConditionSql("a2", params);
        String z3 = PayrollTableSqlSupport.zoneConditionSql("a3", params);
        String za = PayrollTableSqlSupport.zoneConditionSql("a", params);
        return "hros_employee e JOIN (SELECT a.employee_id, COUNT(*) AS version_count,"
                + " COALESCE((SELECT a2.id FROM hros_sal_archive a2 WHERE a2.employee_id = a.employee_id"
                + " AND a2.deleted = false AND " + z2 + " AND a2.enable_date <= :base_today"
                + " ORDER BY a2.id DESC LIMIT 1),"
                + " (SELECT a3.id FROM hros_sal_archive a3 WHERE a3.employee_id = a.employee_id"
                + " AND a3.deleted = false AND " + z3 + " ORDER BY a3.id ASC LIMIT 1)) AS current_id"
                + " FROM hros_sal_archive a WHERE a.deleted = false AND " + za
                + " GROUP BY a.employee_id) arch_agg ON arch_agg.employee_id = e.id"
                + " LEFT JOIN hros_sal_archive cur ON cur.id = arch_agg.current_id";
    }

    private List<String> archivesPredicates(String keyword, Set<Long> visible, Map<String, Object> params) {
        List<String> preds = new ArrayList<>();
        preds.add("e.deleted = false");
        PayrollTableSqlSupport.appendVisibleEmployees("e.id", visible, preds, params);
        PayrollTableSqlSupport.appendLike("e.emp_name", keyword, "base_kw", preds, params);
        return preds;
    }

    private List<String> settlementPredicates(String keyword, Set<Long> visible, Map<String, Object> params) {
        List<String> preds = PayrollTableSqlSupport.baseZonePredicates("s", params);
        PayrollTableSqlSupport.appendVisibleEmployees("s.employee_id", visible, preds, params);
        String nameExpr = "COALESCE(NULLIF(BTRIM(e.emp_name), ''), '" + PayrollConstants.EMPLOYEE_DELETED_TEXT + "')";
        PayrollTableSqlSupport.appendLike(nameExpr, keyword, "base_kw", preds, params);
        return preds;
    }

    private List<PayrollArchiveRowView> mapArchiveRows(List<Long> empIds) {
        if (empIds.isEmpty()) {
            return List.of();
        }
        Map<Long, EmployeeRow> empMap = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, e -> e, (a, b) -> a));
        Map<Long, List<PayrollArchiveEntity>> byEmp = archiveMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                                .in(PayrollArchiveEntity::getEmployeeId, empIds)
                                .orderByDesc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollArchiveEntity::getEmployeeId));
        LocalDate today = OaTime.today();
        List<PayrollArchiveRowView> out = new ArrayList<>(empIds.size());
        for (Long empId : empIds) {
            EmployeeRow emp = empMap.get(empId);
            List<PayrollArchiveEntity> versions = byEmp.getOrDefault(empId, List.of());
            if (emp == null || versions.isEmpty()) {
                continue;
            }
            PayrollArchiveEntity cur = versions.stream()
                    .filter(v -> v.getEnableDate() != null && !v.getEnableDate().isAfter(today))
                    .findFirst().orElse(versions.get(versions.size() - 1));
            BigDecimal total = PayrollCalcSupport.archiveTotal(PayrollCalcSupport.readArchiveItems(cur.getItemValues()));
            out.add(PayrollMapping.archiveRow(emp, total, versions.size(), cur));
        }
        return out;
    }

    private List<PayrollSettlementsReadResult.SettlementRow> mapSettlementRows(List<Long> ids) {
        if (ids.isEmpty()) {
            return List.of();
        }
        Map<Long, EmployeeRow> employees = queryService.allEmployeeRows().stream()
                .collect(Collectors.toMap(EmployeeRow::employeeId, e -> e, (a, b) -> a));
        return TableFilterOrderSupport.orderedByIds(ids, settlementMapper.selectBatchIds(ids),
                        PayrollSettlementEntity::getId)
                .stream().map(s -> PayrollMapping.settlementRow(s, employees.get(s.getEmployeeId()))).toList();
    }
}
