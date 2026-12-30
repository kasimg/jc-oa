package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.IntentRowView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelIntentMapping;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 待入职池读服务: 待入职 (-1) 与放弃入职 (-2) 两列表共用 (支持表头筛选、三态排序、交叉分面与组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelIntentQueryService {

    private static final String FROM_SQL = "hros_employee e"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false";
    private static final String DEFAULT_ORDER_BY = "e.id DESC";
    private static final String ID_EXPR = "e.id";

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmployeeQueryService employeeQueryService;
    private final OrgDataScopeService dataScope;
    private final PersonnelFlowFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 待入职池分页 (workStatus 只收 -1 / -2, 其余折默认 -1)。 */
    public PageView<IntentRowView> page(int workStatus, String keyword, String colFilters,
            String sortKey, String sortDir, long page, long size) {
        int status = normalizeStatus(workStatus);
        TableFilterRegistry registry = filterRegistry.intentsRegistry(
                status == WorkStatusEnum.GIVE_UP.code());
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_INTENTS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(status, keyword, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        List<IntentRowView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), employeeMapper.selectBatchIds(idPage.rows()),
                        PersonnelEmployeeEntity::getId).stream()
                .map(e -> PersonnelIntentMapping.row(e, departments.get(e.getDepartmentId()),
                        positions.get(e.getPositionId())))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 待入职池交叉分面聚合。 */
    public TableFacetResult facets(int workStatus, String keyword, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        int status = normalizeStatus(workStatus);
        TableFilterRegistry registry = filterRegistry.intentsRegistry(
                status == WorkStatusEnum.GIVE_UP.code());
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_INTENTS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_INTENTS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(status, keyword, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_INTENTS, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    private static List<String> buildBasePredicates(int status, String keyword, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false AND e.work_status = :base_status");
        params.put("base_status", status);
        if (visible != null) {
            predicates.add("e.id IN (:base_scope_ids)");
            params.put("base_scope_ids", visible);
        }
        String like = OaTexts.trim(keyword);
        if (OaTexts.hasText(like)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(
                    like.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(e.emp_no, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(e.mobile, '')) LIKE :base_kw ESCAPE '\\')");
        }
        return predicates;
    }

    private static int normalizeStatus(int workStatus) {
        return workStatus == WorkStatusEnum.GIVE_UP.code()
                ? WorkStatusEnum.GIVE_UP.code() : WorkStatusEnum.NOT_FILLED.code();
    }
}
