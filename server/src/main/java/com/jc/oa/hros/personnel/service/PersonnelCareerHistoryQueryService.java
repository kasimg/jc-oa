package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.web.PageSupport;
import com.jc.oa.common.web.dto.PageView;
import com.jc.oa.common.web.tablefilter.TableFilterGate;
import com.jc.oa.common.web.tablefilter.TableFilterOrderSupport;
import com.jc.oa.common.web.tablefilter.TableFilterParams;
import com.jc.oa.common.web.tablefilter.TableFilterRegistry;
import com.jc.oa.common.web.tablefilter.dto.TableFacetResult;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import com.jc.oa.hros.org.service.OrgJobLevelQueryService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelProps;
import com.jc.oa.hros.personnel.dto.CareerRowView;
import com.jc.oa.hros.personnel.dto.HistoryRowView;
import com.jc.oa.hros.personnel.dto.ProbationRowView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpCareerEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpFormalTaskEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmpHistoryEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.mapper.PersonnelApprovalRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpCareerMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpFormalTaskMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpHistoryMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelFlowMapping;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事动态 / 任职记录 / 试用到期提醒读服务 (支持表头筛选、三态排序、交叉分面与组织数据范围)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelCareerHistoryQueryService {

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelEmpFormalTaskMapper formalTaskMapper;
    private final PersonnelApprovalRefMapper approvalRefMapper;
    private final PersonnelEmpHistoryMapper historyMapper;
    private final PersonnelEmpCareerMapper careerMapper;
    private final PersonnelEmployeeQueryService employeeQueryService;
    private final OrgJobLevelQueryService jobLevelQueryService;
    private final OrgDataScopeService dataScope;
    private final PersonnelProps props;
    private final PersonnelFlowFilterRegistry filterRegistry;
    private final PersonnelEmployeeValidator employeeValidator;
    private final TableFilterGate tableFilterGate;

    /** 人事动态分页 */
    public PageView<HistoryRowView> historiesPage(Long employeeId, String keyword,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.historyRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_HISTORY, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.historyPredicates(
                employeeId, keyword, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "h.id",
                PersonnelFlowSqlSupport.HISTORY_FROM, basePredicates, baseParams,
                PersonnelFlowSqlSupport.HISTORY_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<HistoryRowView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), historyMapper.selectBatchIds(idPage.rows()),
                        PersonnelEmpHistoryEntity::getId).stream()
                .map(PersonnelFlowMapping::history).toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 人事动态交叉分面 */
    public TableFacetResult historyFacets(Long employeeId, String keyword, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.historyRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_HISTORY, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_HISTORY, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.historyPredicates(
                employeeId, keyword, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_HISTORY, registry, parsed,
                facetCol, facetKw, limit, PersonnelFlowSqlSupport.HISTORY_FROM,
                basePredicates, baseParams);
    }

    /** 员工任职记录 */
    public List<CareerRowView> careers(Long employeeId, String colFilters, String sortKey,
            String sortDir) {
        PersonnelEmployeeEntity employee = employeeValidator.requireVisible(employeeId);
        TableFilterRegistry registry = filterRegistry.careersRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_CAREERS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.careerPredicates(
                employee.getId(), baseParams);
        List<Long> ids = tableFilterGate.queryAllIds(registry, parsed, "c.id",
                PersonnelFlowSqlSupport.CAREERS_FROM, basePredicates, baseParams,
                PersonnelFlowSqlSupport.CAREERS_ORDER);
        if (ids.isEmpty()) {
            return List.of();
        }
        List<PersonnelEmpCareerEntity> rows = TableFilterOrderSupport.orderedByIds(
                ids, careerMapper.selectBatchIds(ids), PersonnelEmpCareerEntity::getId);
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, String> levels = jobLevelQueryService.nameById();
        return rows.stream()
                .map(c -> PersonnelFlowMapping.career(c, employee.getEmpName(), employee.getEmpNo(),
                        departments, positions, levels))
                .toList();
    }

    /** 员工任职记录交叉分面 */
    public TableFacetResult careerFacets(Long employeeId, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        PersonnelEmployeeEntity employee = employeeValidator.requireVisible(employeeId);
        TableFilterRegistry registry = filterRegistry.careersRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_CAREERS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_CAREERS, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.careerPredicates(
                employee.getId(), baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_CAREERS, registry, parsed,
                facetCol, facetKw, limit, PersonnelFlowSqlSupport.CAREERS_FROM,
                basePredicates, baseParams);
    }

    /** 试用到期提醒 */
    public List<ProbationRowView> probations(String colFilters, String sortKey, String sortDir) {
        TableFilterRegistry registry = filterRegistry.probationsRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_PROBATIONS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return List.of();
        }
        LocalDate remindEnd = OaTime.today().plusDays(props.probationRemindDays());
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.probationPredicates(
                remindEnd, visible, baseParams);
        List<Long> ids = tableFilterGate.queryAllIds(registry, parsed, "e.id",
                PersonnelFlowSqlSupport.PROBATIONS_FROM, basePredicates, baseParams,
                PersonnelFlowSqlSupport.PROBATIONS_ORDER);
        if (ids.isEmpty()) {
            return List.of();
        }
        int maxRows = Math.toIntExact(OaConstants.PAGE_MAX_SIZE);
        List<Long> cappedIds = ids.size() > maxRows ? ids.subList(0, maxRows) : ids;
        List<PersonnelEmployeeEntity> rows = TableFilterOrderSupport.orderedByIds(
                cappedIds, employeeMapper.selectBatchIds(cappedIds),
                PersonnelEmployeeEntity::getId);
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, Integer> approvalStatus = pendingFormalApprovalByEmployee(rows.stream()
                .map(PersonnelEmployeeEntity::getId).collect(Collectors.toSet()));
        return rows.stream()
                .map(e -> PersonnelFlowMapping.probation(e,
                        departments.get(e.getDepartmentId()),
                        positions.get(e.getPositionId()),
                        approvalStatus.get(e.getId())))
                .toList();
    }

    /** 试用到期提醒交叉分面 */
    public TableFacetResult probationFacets(String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.probationsRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_PROBATIONS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_PROBATIONS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        LocalDate remindEnd = OaTime.today().plusDays(props.probationRemindDays());
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.probationPredicates(
                remindEnd, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_PROBATIONS, registry, parsed,
                facetCol, facetKw, limit, PersonnelFlowSqlSupport.PROBATIONS_FROM,
                basePredicates, baseParams);
    }

    private Map<Long, Integer> pendingFormalApprovalByEmployee(Set<Long> employeeIds) {
        if (employeeIds.isEmpty()) {
            return Map.of();
        }
        Map<Long, Integer> approvalStatus = new LinkedHashMap<>();
        approvalRefMapper.forms().forEach(r -> approvalStatus.put(r.id(), r.status()));
        Map<Long, Integer> out = new LinkedHashMap<>();
        formalTaskMapper.selectList(Wrappers.<PersonnelEmpFormalTaskEntity>lambdaQuery()
                        .eq(PersonnelEmpFormalTaskEntity::getStatus,
                                PersonnelConstants.FORMAL_PENDING)
                        .in(PersonnelEmpFormalTaskEntity::getEmployeeId, employeeIds))
                .forEach(t -> {
                    if (t.getApprovalFormId() != null) {
                        out.put(t.getEmployeeId(), approvalStatus.get(t.getApprovalFormId()));
                    }
                });
        return out;
    }
}
