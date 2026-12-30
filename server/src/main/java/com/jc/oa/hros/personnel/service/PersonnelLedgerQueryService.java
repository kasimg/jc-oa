package com.jc.oa.hros.personnel.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult.LedgerPageView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpCareerEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFormalTaskEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpCareerMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFormalTaskMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelTransferMapper;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事异动台账读服务 (GET /api/personnel/transfer/ledger?tab=): 入职/转正/调动/离职四页签。
 * 全面接入 TableFilterGate 表头筛选、三态排序与交叉分面, 并与导出共享同口径。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelLedgerQueryService {

    private static final String ENTRY_FROM = "hros_emp_career c"
            + " LEFT JOIN hros_employee e ON e.id = c.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_department d ON d.id = c.dep_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = c.position_id AND p.deleted = false"
            + " LEFT JOIN hros_job_level jl ON jl.id = c.job_level_id AND jl.deleted = false"
            + " LEFT JOIN hros_employee ld ON ld.id = d.leader_emp_id AND ld.deleted = false"
            + " LEFT JOIN sys_user u ON u.id = c.created_by AND u.deleted = false";

    private static final String FORMAL_FROM = "hros_emp_formal_task ft"
            + " LEFT JOIN hros_employee e ON e.id = ft.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_department d ON d.id = ft.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = ft.position_id AND p.deleted = false"
            + " LEFT JOIN hros_job_level jl ON jl.id = ft.job_level_id AND jl.deleted = false"
            + " LEFT JOIN hros_employee ld ON ld.id = d.leader_emp_id AND ld.deleted = false"
            + " LEFT JOIN sys_user u ON u.id = ft.created_by AND u.deleted = false";

    private static final String CHANGE_FROM = "hros_employee_transfer t"
            + " LEFT JOIN hros_employee e ON e.id = t.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_department nd ON nd.id = t.new_department_id AND nd.deleted = false"
            + " LEFT JOIN hros_department od ON od.id = t.old_department_id AND od.deleted = false"
            + " LEFT JOIN hros_position np ON np.id = t.new_position_id AND np.deleted = false"
            + " LEFT JOIN hros_position op ON op.id = t.old_position_id AND op.deleted = false"
            + " LEFT JOIN hros_job_level njl ON njl.id = t.new_job_level_id AND njl.deleted = false"
            + " LEFT JOIN hros_job_level ojl ON ojl.id = t.old_job_level_id AND ojl.deleted = false"
            + " LEFT JOIN hros_employee nld ON nld.id = nd.leader_emp_id AND nld.deleted = false";

    private static final String LEAVE_FROM = "hros_employee_leave s"
            + " LEFT JOIN hros_employee e ON e.id = s.employee_id AND e.deleted = false"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false"
            + " LEFT JOIN hros_job_level jl ON jl.id = e.job_level_id AND jl.deleted = false"
            + " LEFT JOIN hros_employee ld ON ld.id = d.leader_emp_id AND ld.deleted = false";

    private final PersonnelEmpCareerMapper careerMapper;
    private final PersonnelEmpFormalTaskMapper formalTaskMapper;
    private final PersonnelTransferMapper transferMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelLedgerRowAssembler rowAssembler;
    private final OrgDataScopeService dataScope;
    private final PersonnelLedgerFilterRegistry ledgerFilterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 台账分页 (tab: entry/formal/change/leave, 非法折 PER-1108)。 */
    public LedgerPageView ledgerPage(String tab, String keyword, String colFilters, String sortKey,
            String sortDir, long page, long size) {
        TabSpec spec = requireTabSpec(tab);
        TableFilterRegistry registry = ledgerFilterRegistry.registryFor(tab);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_TRANSFER_LEDGER, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new LedgerPageView(0L, PageSupport.clampPage(page), PageSupport.clampSize(size),
                    List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildPredicates(spec, keyword, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, spec.idExpr(),
                spec.fromSql(), basePredicates, baseParams, spec.orderBy(), page, size);
        if (idPage.rows().isEmpty()) {
            return new LedgerPageView(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return new LedgerPageView(idPage.total(), idPage.page(), idPage.size(),
                assembleRows(tab, idPage.rows()));
    }

    /** 台账交叉分面聚合。 */
    public TableFacetResult ledgerFacets(String tab, String keyword, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        TabSpec spec = requireTabSpec(tab);
        TableFilterRegistry registry = ledgerFilterRegistry.registryFor(tab);
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_TRANSFER_LEDGER, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_TRANSFER_LEDGER, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildPredicates(spec, keyword, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_TRANSFER_LEDGER, registry, parsed,
                facetCol, facetKw, limit, spec.fromSql(), basePredicates, baseParams);
    }

    /** 台账全量行 (导出用, 与页面共享表头筛选、排序及组织数据范围)。 */
    public List<?> ledgerRows(String tab, String keyword, String colFilters, String sortKey,
            String sortDir) {
        TabSpec spec = requireTabSpec(tab);
        TableFilterRegistry registry = ledgerFilterRegistry.registryFor(tab);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_TRANSFER_LEDGER, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildPredicates(spec, keyword, visible, baseParams);
        List<Long> ids = tableFilterGate.queryAllIds(registry, parsed, spec.idExpr(),
                spec.fromSql(), basePredicates, baseParams, spec.orderBy());
        return ids.isEmpty() ? List.of() : assembleRows(tab, ids);
    }

    private List<?> assembleRows(String tab, List<Long> ids) {
        return switch (tab) {
            case PersonnelConstants.LEDGER_TAB_ENTRY -> rowAssembler.entryRows(
                    TableFilterOrderSupport.orderedByIds(ids, careerMapper.selectBatchIds(ids),
                            PersonnelEmpCareerEntity::getId));
            case PersonnelConstants.LEDGER_TAB_FORMAL -> rowAssembler.formalRows(
                    TableFilterOrderSupport.orderedByIds(ids, formalTaskMapper.selectBatchIds(ids),
                            PersonnelEmpFormalTaskEntity::getId));
            case PersonnelConstants.LEDGER_TAB_CHANGE -> rowAssembler.changeRows(
                    TableFilterOrderSupport.orderedByIds(ids, transferMapper.selectBatchIds(ids),
                            PersonnelTransferEntity::getId));
            case PersonnelConstants.LEDGER_TAB_LEAVE -> rowAssembler.leaveRows(
                    TableFilterOrderSupport.orderedByIds(ids, leaveMapper.selectBatchIds(ids),
                            PersonnelLeaveEntity::getId));
            default -> throw PersonnelErrorCode.LEDGER_TAB_INVALID.of(OaTexts.text(tab));
        };
    }

    private static List<String> buildPredicates(TabSpec spec, String keyword, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add(spec.baseCondition());
        PersonnelFlowSqlSupport.appendScope(spec.empCol(), visible, predicates, params);
        PersonnelFlowSqlSupport.appendEmpKeyword("e", keyword, predicates, params);
        return predicates;
    }

    private static TabSpec requireTabSpec(String tab) {
        return switch (tab) {
            case PersonnelConstants.LEDGER_TAB_ENTRY -> new TabSpec(
                    "c.id", "c.employee_id", ENTRY_FROM,
                    "c.deleted = false AND c.record_type = " + PersonnelConstants.CAREER_ENTRY,
                    "c.id DESC");
            case PersonnelConstants.LEDGER_TAB_FORMAL -> new TabSpec(
                    "ft.id", "ft.employee_id", FORMAL_FROM,
                    "ft.deleted = false AND ft.status = " + PersonnelConstants.FORMAL_CONFIRMED,
                    "ft.id DESC");
            case PersonnelConstants.LEDGER_TAB_CHANGE -> new TabSpec(
                    "t.id", "t.employee_id", CHANGE_FROM,
                    "t.deleted = false AND t.status = " + PersonnelConstants.TRANSFER_EFFECTIVE,
                    "t.id DESC");
            case PersonnelConstants.LEDGER_TAB_LEAVE -> new TabSpec(
                    "s.id", "s.employee_id", LEAVE_FROM,
                    "s.deleted = false AND s.confirm_status = "
                            + PersonnelConstants.LEAVE_CONFIRMED,
                    "s.id DESC");
            default -> throw PersonnelErrorCode.LEDGER_TAB_INVALID.of(OaTexts.text(tab));
        };
    }

    private record TabSpec(String idExpr, String empCol, String fromSql, String baseCondition,
            String orderBy) {
    }
}
