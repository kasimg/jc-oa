package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.TableFilterSqlSupport;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.BasePerfRuleView;
import com.jc.oa.hros.payroll.dto.PayrollBaseRosterArchiveView;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper.BaseEmpRow;
import com.jc.oa.hros.payroll.mapper.PayrollOrgRefMapper;
import com.jc.oa.hros.payroll.service.support.BasePerfRuleFilterRegistry;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.ArchiveItem;
import com.jc.oa.hros.payroll.service.support.PayrollEmployeeFilterRegistry;
import com.jc.oa.hros.payroll.service.support.PayrollTableSqlSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地薪酬专属列表 (花名册个人定薪 & 项目绩效规则) 表头筛选、排序与交叉分面查询服务。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PayrollBaseTableQueryService {

    private final PayrollEmployeeFilterRegistry empRegistry;
    private final BasePerfRuleFilterRegistry perfRegistry;
    private final TableFilterGate gate;
    private final PayrollQueryService queryService;
    private final PayrollZoneService zoneService;
    private final PayrollBaseOperatingValidator validator;
    private final PayrollArchiveMapper archiveMapper;
    private final PayrollEmployeeRefMapper employeeRefMapper;
    private final PayrollOrgRefMapper orgRefMapper;
    private final BasePerfRuleQueryService perfRuleQueryService;

    /** 基地花名册个人定薪分页。 */
    public PageView<PayrollBaseRosterArchiveView> rosterArchives(String readKey, long baseId,
            String keyword, String colFilters, String sortKey, String sortDir, long page, long size) {
        List<PayrollItemEntity> baseItems = baseItems();
        Map<String, String> deptLabels = deptLabels();
        TableFilterRegistry reg = empRegistry.baseArchives(baseItems, deptLabels);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Set<Long> baseDepts = zoneService.baseDepartmentIds(baseId);
        if (baseDepts.isEmpty()) {
            var p = PageSupport.<PayrollBaseRosterArchiveView>of(page, size);
            return PageView.of(0, p.getCurrent(), p.getSize(), List.of());
        }
        Map<String, Object> params = new LinkedHashMap<>();
        String fromSql = baseArchivesFrom(params);
        List<String> basePreds = baseArchivesPredicates(baseDepts, keyword, params);
        PageView<Long> idPage = gate.queryPagedIds(reg, parsed, "e.id", fromSql,
                basePreds, params, "e.id ASC", page, size);
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                mapBaseArchiveRows(idPage.rows(), deptLabels, baseItems));
    }

    /** 基地花名册个人定薪列交叉分面。 */
    public TableFacetResult rosterArchivesFacets(String readKey, long baseId, String keyword,
            String colFilters, String facetCol, String facetKw, Integer limit) {
        List<PayrollItemEntity> baseItems = baseItems();
        Map<String, String> deptLabels = deptLabels();
        TableFilterRegistry reg = empRegistry.baseArchives(baseItems, deptLabels);
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Set<Long> baseDepts = zoneService.baseDepartmentIds(baseId);
        if (baseDepts.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> params = new LinkedHashMap<>();
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                baseArchivesFrom(params), baseArchivesPredicates(baseDepts, keyword, params), params);
    }

    /** 基地项目绩效规则列表 (支持表头筛选与排序)。 */
    public List<BasePerfRuleView> perfRules(String readKey, long baseId, String keyword,
            String colFilters, String sortKey, String sortDir) {
        TableFilterRegistry reg = perfRegistry.registry();
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, sortKey, sortDir);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put(BasePerfRuleFilterRegistry.PARAM_BASE_ID, baseId);
        List<Long> detailIds = gate.queryAllIds(reg, parsed, "pr.pricing_detail_id",
                BasePerfRuleFilterRegistry.FROM_SQL, perfRulePredicates(keyword, params),
                params, BasePerfRuleFilterRegistry.DEFAULT_ORDER_BY);
        Map<Long, BasePerfRuleView> byDetail = perfRuleQueryService.listRules(baseId, keyword).stream()
                .collect(Collectors.toMap(BasePerfRuleView::pricingDetailId, v -> v, (a, b) -> a));
        return TableFilterOrderSupport.orderedByIds(detailIds, byDetail);
    }

    /** 基地项目绩效规则列交叉分面。 */
    public TableFacetResult perfRulesFacets(String readKey, long baseId, String keyword,
            String colFilters, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry reg = perfRegistry.registry();
        gate.validateFacetCol(readKey, reg, facetCol);
        TableFilterParams parsed = gate.parseAndValidate(readKey, reg, colFilters, null, null);
        Map<String, Object> params = new LinkedHashMap<>();
        params.put(BasePerfRuleFilterRegistry.PARAM_BASE_ID, baseId);
        return gate.queryFacets(readKey, reg, parsed, facetCol, facetKw, limit,
                BasePerfRuleFilterRegistry.FROM_SQL, perfRulePredicates(keyword, params), params);
    }

    private List<PayrollItemEntity> baseItems() {
        return queryService.allItems().stream().filter(validator::isArchiveBaseItem).toList();
    }

    private Map<String, String> deptLabels() {
        Map<String, String> out = new LinkedHashMap<>();
        for (PayrollOrgRefMapper.DepartmentRow d : orgRefMapper.allDepartments()) {
            out.put(String.valueOf(d.departmentId()), OaTexts.text(d.departmentName()));
        }
        return out;
    }

    private String baseArchivesFrom(Map<String, Object> params) {
        params.put("base_today", OaTime.today());
        String za = PayrollTableSqlSupport.zoneConditionSql("a", params);
        String za2 = PayrollTableSqlSupport.zoneConditionSql("a2", params);
        return "hros_employee e"
                + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
                + " LEFT JOIN (SELECT a.employee_id, COUNT(*) AS version_count FROM hros_sal_archive a"
                + " WHERE a.deleted = false AND " + za + " GROUP BY a.employee_id) arch_agg"
                + " ON arch_agg.employee_id = e.id"
                + " LEFT JOIN LATERAL (SELECT a2.enable_date, a2.item_values FROM hros_sal_archive a2"
                + " WHERE a2.employee_id = e.id AND a2.deleted = false AND " + za2
                + " ORDER BY (a2.enable_date <= :base_today) DESC,"
                + " CASE WHEN a2.enable_date <= :base_today THEN a2.enable_date END DESC NULLS LAST,"
                + " CASE WHEN a2.enable_date <= :base_today THEN a2.id END DESC NULLS LAST,"
                + " a2.enable_date ASC, a2.id ASC LIMIT 1) cur ON true";
    }

    private List<String> baseArchivesPredicates(Set<Long> baseDepts, String keyword,
            Map<String, Object> params) {
        List<String> preds = new ArrayList<>();
        preds.add("e.deleted = false");
        preds.add("e.work_status <> " + PayrollConstants.EMPLOYEE_STATUS_LEFT);
        preds.add("e.department_id IN (:base_dept_ids)");
        params.put("base_dept_ids", new ArrayList<>(baseDepts));
        String trimmed = OaTexts.trim(keyword);
        if (OaTexts.hasText(trimmed)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
            preds.add("(LOWER(COALESCE(e.emp_no, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(d.name, '')) LIKE :base_kw ESCAPE '\\')");
        }
        return preds;
    }

    private List<PayrollBaseRosterArchiveView> mapBaseArchiveRows(List<Long> empIds,
            Map<String, String> deptLabels, List<PayrollItemEntity> baseItems) {
        if (empIds.isEmpty()) {
            return List.of();
        }
        Map<Long, BaseEmpRow> empMap = employeeRefMapper.baseEmployees().stream()
                .collect(Collectors.toMap(BaseEmpRow::employeeId, e -> e, (a, b) -> a));
        Map<Long, List<PayrollArchiveEntity>> byEmp = archiveMapper.selectList(
                        PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                                .in(PayrollArchiveEntity::getEmployeeId, empIds)
                                .orderByDesc(PayrollArchiveEntity::getEnableDate)
                                .orderByDesc(PayrollArchiveEntity::getId), PayrollArchiveEntity::getZone))
                .stream().collect(Collectors.groupingBy(PayrollArchiveEntity::getEmployeeId));
        LocalDate today = OaTime.today();
        List<PayrollBaseRosterArchiveView> out = new ArrayList<>(empIds.size());
        for (Long empId : empIds) {
            BaseEmpRow emp = empMap.get(empId);
            if (emp != null) {
                out.add(toRow(emp, deptLabels.get(String.valueOf(emp.departmentId())),
                        byEmp.getOrDefault(empId, List.of()), baseItems, today));
            }
        }
        return out;
    }

    private static PayrollBaseRosterArchiveView toRow(BaseEmpRow emp, String deptName,
            List<PayrollArchiveEntity> versions, List<PayrollItemEntity> baseItems, LocalDate today) {
        PayrollArchiveEntity current = versions.stream()
                .filter(v -> v.getEnableDate() != null && !v.getEnableDate().isAfter(today))
                .findFirst().orElse(versions.isEmpty() ? null : versions.get(versions.size() - 1));
        Map<Long, BigDecimal> personal = current == null ? Map.of()
                : PayrollCalcSupport.readArchiveItems(current.getItemValues()).stream()
                        .collect(Collectors.toMap(ArchiveItem::itemId, ArchiveItem::amount, (a, b) -> a));
        List<PayrollBaseRosterArchiveView.ItemAmount> itemAmounts = baseItems.stream()
                .map(i -> new PayrollBaseRosterArchiveView.ItemAmount(
                        i.getId(), OaTexts.text(i.getName()), personal.getOrDefault(i.getId(), BigDecimal.ZERO)))
                .toList();
        BigDecimal total = current == null ? BigDecimal.ZERO
                : PayrollCalcSupport.archiveTotal(PayrollCalcSupport.readArchiveItems(current.getItemValues()));
        String enableDate = current == null || current.getEnableDate() == null
                ? OaConstants.EMPTY : current.getEnableDate().format(OaTime.DATE);
        return new PayrollBaseRosterArchiveView(emp.employeeId(), OaTexts.text(emp.empNo()),
                OaTexts.text(emp.empName()), OaTexts.text(deptName), total, versions.size(), enableDate, itemAmounts);
    }

    private static List<String> perfRulePredicates(String keyword, Map<String, Object> params) {
        List<String> preds = new ArrayList<>();
        String trimmed = OaTexts.trim(keyword);
        if (OaTexts.hasText(trimmed)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(trimmed.toLowerCase(Locale.ROOT)) + "%");
            preds.add("(LOWER(COALESCE(pr.project_code, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(pr.project_name, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(pr.stage, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(pr.data_type, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(pr.unit, '')) LIKE :base_kw ESCAPE '\\')");
        }
        return preds;
    }
}
