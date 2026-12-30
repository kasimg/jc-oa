package com.jc.oa.hros.contract.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.contract.ContractConstants;
import com.jc.oa.hros.contract.dto.ContractNeedTerminateRowView;
import com.jc.oa.hros.contract.dto.ContractNotSignedRowView;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.ContractAggRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.LastEndRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.NeedTerminatePageRow;
import com.jc.oa.hros.contract.mapper.ContractEmployeeRefMapper.NotSignedPageRow;
import com.jc.oa.hros.contract.mapping.ContractMapping;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 合同人头读服务: 未签员工页 / 待解除员工页 (支持表头筛选、三态排序、交叉分面及组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelContractRosterQueryService {

    private static final String NOT_SIGNED_FROM = "hros_employee e"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false"
            + " LEFT JOIN LATERAL ("
            + "   SELECT MAX(c.end_date) AS last_end_date FROM hros_emp_contract c"
            + "   WHERE c.deleted = false AND c.employee_id = e.id"
            + " ) lc ON true";
    private static final String NOT_SIGNED_ORDER = "e.hire_date DESC, e.id DESC";

    private static final String NEED_TERMINATE_FROM = "hros_employee e"
            + " JOIN LATERAL ("
            + "   SELECT l.leave_date FROM hros_employee_leave l"
            + "   WHERE l.employee_id = e.id AND l.deleted = false AND l.confirm_status = 0"
            + "   ORDER BY l.id DESC LIMIT 1"
            + " ) l ON true"
            + " JOIN LATERAL ("
            + "   SELECT COUNT(c.id) AS contract_count, MIN(c.end_date) AS min_end_date,"
            + "          MAX(c.end_date) AS max_end_date"
            + "   FROM hros_emp_contract c"
            + "   WHERE c.employee_id = e.id AND c.deleted = false AND c.status IN (0, 3)"
            + "   HAVING COUNT(c.id) > 0"
            + " ) ca ON true";
    private static final String NEED_TERMINATE_ORDER = "l.leave_date ASC, e.id ASC";
    private static final String ID_EXPR = "e.id";
    private static final String PARAM_SCOPE = "base_scope_ids";
    private static final String PARAM_KW = "base_kw";

    private final ContractEmployeeRefMapper refMapper;
    private final OrgDataScopeService dataScope;
    private final ContractFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 未签员工分页 (含表头筛选/排序/组织数据范围)。 */
    public PageView<ContractNotSignedRowView> notSignedPage(String keyword, String colFilters,
            String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.notSignedRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ContractConstants.KEY_NOT_SIGNED, registry, colFilters, sortKey, sortDir);
        Set<Long> visibleIds = dataScope.visibleEmployeeIdsOrNull();
        if (visibleIds != null && visibleIds.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildNotSignedPredicates(keyword, visibleIds, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, ID_EXPR,
                NOT_SIGNED_FROM, basePredicates, baseParams, NOT_SIGNED_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, NotSignedPageRow> rowMap = refMapper.notSignedRowsByIds(idPage.rows()).stream()
                .collect(Collectors.toMap(NotSignedPageRow::employeeId, Function.identity(), (a, b) -> a));
        Map<Long, LocalDate> lastEnds = lastEndDateMap(idPage.rows());
        List<ContractNotSignedRowView> rows = new ArrayList<>(idPage.rows().size());
        for (Long id : idPage.rows()) {
            NotSignedPageRow row = rowMap.get(id);
            if (row != null) {
                rows.add(ContractMapping.notSignedRow(row, lastEnds.get(id)));
            }
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 未签员工交叉分面。 */
    public TableFacetResult notSignedFacets(String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.notSignedRegistry();
        tableFilterGate.validateFacetCol(ContractConstants.KEY_NOT_SIGNED, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ContractConstants.KEY_NOT_SIGNED, registry, colFilters, sortKey, sortDir);
        Set<Long> visibleIds = dataScope.visibleEmployeeIdsOrNull();
        if (visibleIds != null && visibleIds.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildNotSignedPredicates(keyword, visibleIds, baseParams);
        return tableFilterGate.queryFacets(ContractConstants.KEY_NOT_SIGNED, registry, parsed,
                facetCol, facetKw, limit, NOT_SIGNED_FROM, basePredicates, baseParams);
    }

    /** 待解除员工分页 (含表头筛选/排序/组织数据范围)。 */
    public PageView<ContractNeedTerminateRowView> needTerminatePage(String keyword, String colFilters,
            String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.needTerminateRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ContractConstants.KEY_NEED_TERMINATE, registry, colFilters, sortKey, sortDir);
        Set<Long> visibleIds = dataScope.visibleEmployeeIdsOrNull();
        if (visibleIds != null && visibleIds.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildNeedTerminatePredicates(keyword, visibleIds, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, ID_EXPR,
                NEED_TERMINATE_FROM, basePredicates, baseParams, NEED_TERMINATE_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, NeedTerminatePageRow> rowMap = refMapper.needTerminateRowsByIds(idPage.rows())
                .stream().collect(Collectors.toMap(NeedTerminatePageRow::employeeId,
                        Function.identity(), (a, b) -> a));
        Map<Long, ContractAggRow> aggs = aggMap(idPage.rows());
        List<ContractNeedTerminateRowView> rows = new ArrayList<>(idPage.rows().size());
        for (Long id : idPage.rows()) {
            NeedTerminatePageRow row = rowMap.get(id);
            if (row != null) {
                rows.add(ContractMapping.needTerminateRow(row, aggs.get(id)));
            }
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 待解除员工交叉分面。 */
    public TableFacetResult needTerminateFacets(String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.needTerminateRegistry();
        tableFilterGate.validateFacetCol(ContractConstants.KEY_NEED_TERMINATE, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                ContractConstants.KEY_NEED_TERMINATE, registry, colFilters, sortKey, sortDir);
        Set<Long> visibleIds = dataScope.visibleEmployeeIdsOrNull();
        if (visibleIds != null && visibleIds.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildNeedTerminatePredicates(keyword, visibleIds, baseParams);
        return tableFilterGate.queryFacets(ContractConstants.KEY_NEED_TERMINATE, registry, parsed,
                facetCol, facetKw, limit, NEED_TERMINATE_FROM, basePredicates, baseParams);
    }

    public long notSignedCount(Set<Long> visibleIds) {
        return refMapper.notSignedEmployeeIds(OaTime.today(), null, visibleIds).size();
    }

    public long abnormalCount(Set<Long> visibleIds) {
        List<Long> onDutyIds = refMapper.onDutyEmployeeIds().stream()
                .filter(id -> visibleIds == null || visibleIds.contains(id))
                .toList();
        return onDutyIds.isEmpty() ? 0 : refMapper.countAbnormalContracts(onDutyIds);
    }

    private static List<String> buildNotSignedPredicates(String keyword, Set<Long> visibleIds,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false AND e.work_status IN (1, 2)");
        params.put("base_today", OaTime.today());
        predicates.add("NOT EXISTS (SELECT 1 FROM hros_emp_contract c"
                + " WHERE c.employee_id = e.id AND c.deleted = false AND c.status IN (0, 3)"
                + " AND (c.end_date IS NULL OR c.end_date >= :base_today))");
        appendScopeAndKw(keyword, visibleIds, true, predicates, params);
        return predicates;
    }

    private static List<String> buildNeedTerminatePredicates(String keyword, Set<Long> visibleIds,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false AND e.work_status = 3");
        appendScopeAndKw(keyword, visibleIds, false, predicates, params);
        return predicates;
    }

    private static void appendScopeAndKw(String keyword, Set<Long> visibleIds, boolean withMobile,
            List<String> predicates, Map<String, Object> params) {
        if (visibleIds != null) {
            predicates.add("e.id IN (:" + PARAM_SCOPE + ")");
            params.put(PARAM_SCOPE, visibleIds);
        }
        String trimmed = OaTexts.trim(keyword);
        if (OaTexts.hasText(trimmed)) {
            params.put(PARAM_KW, "%" + TableFilterSqlSupport.escapeLike(
                    trimmed.toLowerCase(Locale.ROOT)) + "%");
            String mobileClause = withMobile
                    ? " OR LOWER(COALESCE(e.mobile, '')) LIKE :" + PARAM_KW + " ESCAPE '\\'" : "";
            predicates.add("(LOWER(COALESCE(e.emp_name, '')) LIKE :" + PARAM_KW + " ESCAPE '\\'"
                    + " OR LOWER(COALESCE(e.emp_no, '')) LIKE :" + PARAM_KW + " ESCAPE '\\'"
                    + mobileClause + ")");
        }
    }

    private Map<Long, LocalDate> lastEndDateMap(List<Long> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        return refMapper.lastContractEndDates(employeeIds).stream()
                .collect(Collectors.toMap(LastEndRow::employeeId, LastEndRow::lastEndDate));
    }

    private Map<Long, ContractAggRow> aggMap(List<Long> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        return refMapper.contractAggregates(employeeIds).stream()
                .collect(Collectors.toMap(ContractAggRow::employeeId, Function.identity()));
    }
}
