package com.jc.oa.hros.contract.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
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
import com.jc.oa.hros.contract.ContractProps;
import com.jc.oa.hros.contract.EcontractConstants;
import com.jc.oa.hros.contract.EcontractErrorCode;
import com.jc.oa.hros.contract.dto.EcontractView;
import com.jc.oa.hros.contract.entity.EcontractEntity;
import com.jc.oa.hros.contract.enums.EcontractStatusEnum;
import com.jc.oa.hros.contract.enums.EcontractTypeEnum;
import com.jc.oa.hros.contract.mapper.EcontractEmployeeRefMapper;
import com.jc.oa.hros.contract.mapper.EcontractMapper;
import com.jc.oa.hros.contract.mapping.EcontractMapping;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.util.OrgIdUtils;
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
 * 电子合同台账读服务: 分页列表与交叉分面 (支持表头筛选、排序及组织数据范围隔离)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class EcontractQueryService {

    private static final String FROM_SQL = "hros_con_contract ec"
            + " LEFT JOIN hros_employee e ON e.id = ec.employee_id AND e.deleted = false";
    private static final String DEFAULT_ORDER_BY = "ec.start_date DESC, ec.id DESC";
    private static final String ID_EXPR = "ec.id";

    private final EcontractMapper contractMapper;
    private final EcontractEmployeeRefMapper employeeRefMapper;
    private final OrgDataScopeService dataScope;
    private final ContractProps contractProps;
    private final EcontractFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 合同分页 (支持表头筛选、三态排序、组织数据范围及传统参数)。 */
    public PageView<EcontractView> contractPage(String rawEmployeeId, String rawType,
            String rawStatus, String keyword, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        Page<EcontractEntity> paging = PageSupport.of(page, size);
        TableFilterRegistry registry = filterRegistry.registry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                EcontractConstants.KEY_CONTRACTS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, paging.getCurrent(), paging.getSize(), List.of());
        }
        LocalDate today = OaTime.today();
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(rawEmployeeId, rawType, rawStatus,
                keyword, visible, today, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        Map<Long, String> names = employeeNames();
        int soonDays = contractProps.expiringSoonDays();
        List<EcontractView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), contractMapper.selectBatchIds(idPage.rows()),
                        EcontractEntity::getId).stream()
                .map(c -> EcontractMapping.econtractView(
                        c, names.get(c.getEmployeeId()), today, soonDays))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 合同交叉分面聚合 (共享主列表筛选与组织数据范围)。 */
    public TableFacetResult facets(String rawEmployeeId, String rawType, String rawStatus,
            String keyword, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.registry();
        tableFilterGate.validateFacetCol(EcontractConstants.KEY_CONTRACTS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                EcontractConstants.KEY_CONTRACTS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(rawEmployeeId, rawType, rawStatus,
                keyword, visible, OaTime.today(), baseParams);
        return tableFilterGate.queryFacets(EcontractConstants.KEY_CONTRACTS, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    /** 合同详情 (写端点回显共用; 查无/非数字 CON-1001) */
    public EcontractView contractDetail(Long id) {
        EcontractEntity c = EcontractErrorCode.CONTRACT_NOT_FOUND.require(findContractOrNull(id));
        return EcontractMapping.econtractView(c, employeeName(c.getEmployeeId()), OaTime.today(),
                contractProps.expiringSoonDays());
    }

    public EcontractEntity findContractOrNull(Long id) {
        return id == null ? null : contractMapper.selectById(id);
    }

    public EcontractEntity findByNo(String contractNo) {
        return contractMapper.selectOne(Wrappers.<EcontractEntity>lambdaQuery()
                .eq(EcontractEntity::getContractNo, contractNo)
                .last(OaConstants.SQL_LIMIT_ONE));
    }

    public String employeeNameOrNull(Long employeeId) {
        return employeeId == null ? null : employeeRefMapper.findEmpNameById(employeeId);
    }

    private List<String> buildBasePredicates(String rawEmployeeId, String rawType, String rawStatus,
            String keyword, Set<Long> visible, LocalDate today, Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("ec.deleted = false");
        if (visible != null) {
            predicates.add("ec.employee_id IN (:base_scope_ids)");
            params.put("base_scope_ids", visible);
        }
        Long empId = OrgIdUtils.parseOrNull(rawEmployeeId);
        if (empId != null) {
            predicates.add("ec.employee_id = :base_emp_id");
            params.put("base_emp_id", empId);
        }
        Integer type = typeFilter(rawType);
        if (type != null) {
            predicates.add("ec.contract_type = :base_type");
            params.put("base_type", type);
        }
        appendStatusPredicate(statusFilter(rawStatus), today, predicates, params);
        String trimmedKw = OaTexts.trim(keyword);
        if (OaTexts.hasText(trimmedKw)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(
                    trimmedKw.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(ec.contract_no, '')) LIKE :base_kw ESCAPE '\\')");
        }
        return predicates;
    }

    private void appendStatusPredicate(Integer status, LocalDate today, List<String> predicates,
            Map<String, Object> params) {
        if (status == null) {
            return;
        }
        int code = status;
        if (code == EcontractStatusEnum.TERMINATED.code()) {
            predicates.add("ec.status = :base_term_st");
            params.put("base_term_st", code);
            return;
        }
        LocalDate soonEnd = today.plusDays(contractProps.expiringSoonDays() + 1L);
        params.put("base_active_st", EcontractStatusEnum.ACTIVE.code());
        params.put("base_today", today);
        params.put("base_soon_end", soonEnd);
        if (code == EcontractStatusEnum.EXPIRING.code()) {
            predicates.add("ec.status = :base_active_st AND ec.end_date >= :base_today"
                    + " AND ec.end_date < :base_soon_end");
        } else if (code == EcontractStatusEnum.EXPIRED.code()) {
            predicates.add("ec.status = :base_active_st AND ec.end_date < :base_today");
        } else if (code == EcontractStatusEnum.ACTIVE.code()) {
            predicates.add("ec.status = :base_active_st AND (ec.end_date IS NULL"
                    + " OR ec.end_date >= :base_soon_end)");
        }
    }

    private static Integer typeFilter(String raw) {
        Integer code = intValue(raw);
        return code == null || EcontractTypeEnum.ofCode(code) == null ? null : code;
    }

    private static Integer statusFilter(String raw) {
        Integer code = intValue(raw);
        return code == null || EcontractStatusEnum.ofCode(code) == null ? null : code;
    }

    private static Integer intValue(String raw) {
        Long parsed = OrgIdUtils.parseOrNull(raw);
        return parsed == null ? null : Math.toIntExact(parsed);
    }

    private Map<Long, String> employeeNames() {
        return employeeRefMapper.activeEmployees().stream().collect(Collectors.toMap(
                EcontractEmployeeRefMapper.EmployeeRow::employeeId,
                EcontractEmployeeRefMapper.EmployeeRow::empName, (a, b) -> a));
    }

    private String employeeName(Long employeeId) {
        return employeeNames().get(employeeId);
    }
}
