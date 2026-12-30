package com.jc.oa.hros.personnel.service;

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
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.LeaveReasonGroupView;
import com.jc.oa.hros.personnel.dto.OnLeaveRowView;
import com.jc.oa.hros.personnel.dto.RecycleRowView;
import com.jc.oa.hros.personnel.dto.TransferRecordView;
import com.jc.oa.hros.personnel.entity.PersonnelEmpRecycleEntity;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.LeaveReasonEnum;
import com.jc.oa.hros.personnel.enums.LeaveReasonGroupEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelApprovalRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmpRecycleMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelTransferMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelFlowMapping;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 人事流程读服务: 异动记录 / 待离职 / 离职原因字典 / 回收站 (人事动态/任职记录/试用提醒见
 * {@link PersonnelCareerHistoryQueryService})。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelFlowQueryService {

    private final PersonnelTransferMapper transferMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelApprovalRefMapper approvalRefMapper;
    private final PersonnelEmpRecycleMapper recycleMapper;
    private final PersonnelEmployeeQueryService employeeQueryService;
    private final OrgDataScopeService dataScope;
    private final PersonnelFlowFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 异动记录分页 */
    public PageView<TransferRecordView> transfersPage(Long employeeId, Integer taskStatus,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.transfersRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_TRANSFERS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.transferPredicates(
                employeeId, taskStatus, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "t.id",
                PersonnelFlowSqlSupport.TRANSFERS_FROM, basePredicates, baseParams,
                PersonnelFlowSqlSupport.TRANSFERS_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<PersonnelTransferEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), transferMapper.selectBatchIds(idPage.rows()),
                PersonnelTransferEntity::getId);
        Map<Long, String> names = employeeNames(records);
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        List<TransferRecordView> rows = records.stream()
                .map(t -> PersonnelFlowMapping.transferRecord(t, names.get(t.getEmployeeId()),
                        departments, positions))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 异动记录交叉分面 */
    public TableFacetResult transferFacets(Long employeeId, Integer taskStatus, String colFilters,
            String sortKey, String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.transfersRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_TRANSFERS, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_TRANSFERS, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.transferPredicates(
                employeeId, taskStatus, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_TRANSFERS, registry, parsed,
                facetCol, facetKw, limit, PersonnelFlowSqlSupport.TRANSFERS_FROM,
                basePredicates, baseParams);
    }

    /** 待离职列表分页 */
    public PageView<OnLeaveRowView> onLeavePage(String keyword, String colFilters, String sortKey,
            String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.onLeaveRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_ON_LEAVE, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.onLeavePredicates(
                keyword, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "e.id",
                PersonnelFlowSqlSupport.ON_LEAVE_FROM, basePredicates, baseParams,
                PersonnelFlowSqlSupport.ON_LEAVE_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<PersonnelEmployeeEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), employeeMapper.selectBatchIds(idPage.rows()),
                PersonnelEmployeeEntity::getId);
        Map<Long, String> departments = employeeQueryService.departmentNames();
        Map<Long, String> positions = employeeQueryService.positionNames();
        Map<Long, Integer> approvalStatus = approvalStatusByFormId();
        List<OnLeaveRowView> rows = records.stream()
                .flatMap(e -> pendingLeaveOf(e.getId()).stream()
                        .map(slip -> PersonnelFlowMapping.onLeave(e, slip,
                                departments.get(e.getDepartmentId()),
                                positions.get(e.getPositionId()),
                                slip.getApprovalFormId() == null ? null
                                        : approvalStatus.get(slip.getApprovalFormId()))))
                .toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 待离职列表交叉分面 */
    public TableFacetResult onLeaveFacets(String keyword, String colFilters, String sortKey,
            String sortDir, String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.onLeaveRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_ON_LEAVE, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_ON_LEAVE, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.onLeavePredicates(
                keyword, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_ON_LEAVE, registry, parsed,
                facetCol, facetKw, limit, PersonnelFlowSqlSupport.ON_LEAVE_FROM,
                basePredicates, baseParams);
    }

    /** 离职原因字典 */
    public List<LeaveReasonGroupView> leaveReasons() {
        return Arrays.stream(LeaveReasonGroupEnum.values())
                .map(group -> new LeaveReasonGroupView(group.text(), group.enabled(),
                        Arrays.stream(LeaveReasonEnum.values())
                                .filter(reason -> reason.group() == group)
                                .map(reason -> new LeaveReasonGroupView.LeaveReasonItemView(
                                        reason.code(), reason.text(), false))
                                .toList()))
                .toList();
    }

    /** 回收站分页 */
    public PageView<RecycleRowView> recyclePage(String colFilters, String sortKey, String sortDir,
            long page, long size) {
        TableFilterRegistry registry = filterRegistry.recycleRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_RECYCLE, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.recyclePredicates(visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "r.id",
                PersonnelFlowSqlSupport.RECYCLE_FROM, basePredicates, baseParams,
                PersonnelFlowSqlSupport.RECYCLE_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<RecycleRowView> rows = TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), recycleMapper.selectBatchIds(idPage.rows()),
                        PersonnelEmpRecycleEntity::getId)
                .stream().map(PersonnelFlowMapping::recycle).toList();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), rows);
    }

    /** 回收站交叉分面 */
    public TableFacetResult recycleFacets(String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.recycleRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_RECYCLE, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_RECYCLE, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = PersonnelFlowSqlSupport.recyclePredicates(visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_RECYCLE, registry, parsed,
                facetCol, facetKw, limit, PersonnelFlowSqlSupport.RECYCLE_FROM,
                basePredicates, baseParams);
    }

    private List<PersonnelLeaveEntity> pendingLeaveOf(Long employeeId) {
        return leaveMapper.selectList(Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                .eq(PersonnelLeaveEntity::getEmployeeId, employeeId)
                .eq(PersonnelLeaveEntity::getConfirmStatus, PersonnelConstants.LEAVE_PENDING)
                .orderByDesc(PersonnelLeaveEntity::getId));
    }

    private Map<Long, Integer> approvalStatusByFormId() {
        Map<Long, Integer> out = new LinkedHashMap<>();
        approvalRefMapper.forms().forEach(r -> out.put(r.id(), r.status()));
        return out;
    }

    private Map<Long, String> employeeNames(List<PersonnelTransferEntity> slips) {
        Set<Long> ids = slips.stream().map(PersonnelTransferEntity::getEmployeeId)
                .filter(Objects::nonNull).collect(Collectors.toSet());
        if (ids.isEmpty()) {
            return Map.of();
        }
        return employeeMapper.selectBatchIds(ids).stream()
                .collect(Collectors.toMap(PersonnelEmployeeEntity::getId,
                        e -> OaTexts.text(e.getEmpName()), (a, b) -> a));
    }
}
