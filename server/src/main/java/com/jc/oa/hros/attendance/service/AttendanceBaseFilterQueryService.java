package com.jc.oa.hros.attendance.service;

import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.dto.AttendanceGroupView;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceMonthlyMapper;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingScopeSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport.BaseNameIndex;
import com.jc.oa.hros.attendance.service.support.AttendanceBaseOperatingSupport.SealedKeyIndex;
import com.jc.oa.hros.attendance.service.support.AttendanceQueryPageSupport;
import com.jc.oa.hros.org.util.OrgIdUtils;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营考勤表头筛选、排序与交叉分面读服务 (按 base_id 与封账固化 base_id 严格隔离)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceBaseFilterQueryService {

    private final AttendanceMonthlyMapper monthlyMapper;
    private final AttendanceBaseOperatingSupport support;
    private final AttendanceBaseOperatingScopeSupport scopeSupport;
    private final AttendanceFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;
    private final AttendanceHeaderFilterQueryService headerFilterQueryService;

    /** 基地考勤组分页 (复用总部组查询并强制 base_id = baseId)。 */
    public PageView<AttendanceGroupView> groups(long baseId, String readKey, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        return headerFilterQueryService.groupPage(
                baseId, readKey, false, keyword, enabled, colFilters, sortKey, sortDir, page, size);
    }

    /** 基地考勤组交叉分面聚合。 */
    public TableFacetResult groupFacets(long baseId, String readKey, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        return headerFilterQueryService.groupFacets(
                baseId, readKey, false, keyword, enabled, colFilters, sortKey, sortDir, facetCol, facetKw, limit);
    }

    /** 基地月报表分页。 */
    public PageView<AttendanceMonthlyView> monthlies(long baseId, String readKey, String year, String month,
            Long groupId, Boolean hasException, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        Integer y = parseIntInRange(year, AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
        Integer m = parseIntInRange(month, AttendanceConstants.MONTH_MIN, AttendanceConstants.MONTH_MAX);
        SealedKeyIndex sealedIndex = support.sealedKeyIndex(baseId, y, m);
        Set<Long> scopeEmps = scopeSupport.resolveMonthlyScope(baseId, y, m, groupId, sealedIndex);
        TableFilterRegistry registry = filterRegistry.baseMonthlies(scopeEmps);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(readKey, registry, colFilters, sortKey, sortDir);
        Page<AttendanceMonthlyEntity> paging = PageSupport.of(page, size);
        if (scopeEmps.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBaseMonthlyPredicates(
                baseId, y, m, groupId, scopeEmps, hasException, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "m.id",
                AttendanceFilterRegistry.BASE_MONTHLY_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.MONTHLY_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceMonthlyEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), monthlyMapper.selectBatchIds(idPage.rows()), AttendanceMonthlyEntity::getId);
        BaseNameIndex names = support.nameIndex();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), records.stream()
                .map(row -> support.toMonthlyView(row, names,
                        sealedIndex.get(row.getEmployeeId(), row.getStatYear(), row.getStatMonth())))
                .toList());
    }

    /** 基地月报表交叉分面聚合。 */
    public TableFacetResult monthlyFacets(long baseId, String readKey, String year, String month,
            Long groupId, Boolean hasException, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        Integer y = parseIntInRange(year, AttendanceConstants.YEAR_MIN, AttendanceConstants.YEAR_MAX);
        Integer m = parseIntInRange(month, AttendanceConstants.MONTH_MIN, AttendanceConstants.MONTH_MAX);
        SealedKeyIndex sealedIndex = support.sealedKeyIndex(baseId, y, m);
        Set<Long> scopeEmps = scopeSupport.resolveMonthlyScope(baseId, y, m, groupId, sealedIndex);
        TableFilterRegistry registry = filterRegistry.baseMonthlies(scopeEmps);
        tableFilterGate.validateFacetCol(readKey, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(readKey, registry, colFilters, sortKey, sortDir);
        if (scopeEmps.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBaseMonthlyPredicates(
                baseId, y, m, groupId, scopeEmps, hasException, baseParams);
        return tableFilterGate.queryFacets(readKey, registry, parsed, facetCol, facetKw, limit,
                AttendanceFilterRegistry.BASE_MONTHLY_FROM, basePredicates, baseParams);
    }

    private List<String> buildBaseMonthlyPredicates(long baseId, Integer y, Integer m, Long groupId,
            Set<Long> scopeEmps, Boolean hasException, Map<String, Object> baseParams) {
        List<String> basePredicates = AttendanceQueryPageSupport.baseMonthlyPredicates(
                baseId, y, m, scopeEmps, hasException, baseParams);
        if (y == null || m == null) {
            Set<Long> curEmps = scopeSupport.baseCurrentMemberIds(baseId, groupId);
            if (curEmps.isEmpty()) {
                basePredicates.add("bseal.employee_id IS NOT NULL");
            } else {
                baseParams.put("base_cur_emps", curEmps);
                basePredicates.add("(bseal.employee_id IS NOT NULL OR m.employee_id IN (:base_cur_emps))");
            }
        }
        return basePredicates;
    }

    private static Integer parseIntInRange(String raw, int min, int max) {
        Long v = OrgIdUtils.parseOrNull(raw);
        return (v == null || v < min || v > max) ? null : v.intValue();
    }
}
