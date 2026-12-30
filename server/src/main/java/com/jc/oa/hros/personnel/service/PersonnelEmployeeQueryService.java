package com.jc.oa.hros.personnel.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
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
import com.jc.oa.hros.org.service.OrgDepartmentQueryService;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.PersonnelErrorCode;
import com.jc.oa.hros.personnel.dto.EmployeeDetailView;
import com.jc.oa.hros.personnel.dto.EmployeeStatusCountView;
import com.jc.oa.hros.personnel.dto.EmployeeView;
import com.jc.oa.hros.personnel.dto.LeaveView;
import com.jc.oa.hros.personnel.dto.TransferView;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import com.jc.oa.hros.personnel.entity.PersonnelTransferEntity;
import com.jc.oa.hros.personnel.enums.WorkStatusEnum;
import com.jc.oa.hros.personnel.mapper.PersonnelEmployeeMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelLeaveMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelRefMapper;
import com.jc.oa.hros.personnel.mapper.PersonnelTransferMapper;
import com.jc.oa.hros.personnel.mapping.PersonnelMapping;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.util.CollectionUtils;

/**
 * 员工读服务: 花名册分页 (/employees 支持表头筛选/排序/交叉分面与组织数据范围)、详情、人员状态统计。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class PersonnelEmployeeQueryService {

    private static final String FROM_SQL = "hros_employee e"
            + " LEFT JOIN hros_department d ON d.id = e.department_id AND d.deleted = false"
            + " LEFT JOIN hros_position p ON p.id = e.position_id AND p.deleted = false"
            + " LEFT JOIN LATERAL ("
            + "   SELECT l.leave_date, l.leave_type FROM hros_employee_leave l"
            + "   WHERE l.deleted = false AND l.employee_id = e.id"
            + "   ORDER BY l.id DESC LIMIT 1"
            + " ) ll ON true";
    private static final String DEFAULT_ORDER_BY = "e.id DESC";
    private static final String ID_EXPR = "e.id";

    private final PersonnelEmployeeMapper employeeMapper;
    private final PersonnelLeaveMapper leaveMapper;
    private final PersonnelTransferMapper transferMapper;
    private final PersonnelRefMapper refMapper;
    private final OrgDepartmentQueryService departmentQueryService;
    private final OrgDataScopeService dataScope;
    private final PersonnelFlowFilterRegistry flowFilterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 分页 (兼容无筛选参调用, 同时支持表头筛选、三态排序与组织数据范围)。 */
    public PageView<EmployeeView> page(String keyword, Long departmentId, List<Integer> workStatuses,
            Integer workType, String colFilters, String sortKey, String sortDir,
            long page, long size) {
        TableFilterRegistry registry = flowFilterRegistry.employeesRegistry();
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_EMPLOYEES, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0L, PageSupport.clampPage(page), PageSupport.clampSize(size), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(keyword, departmentId, workStatuses,
                workType, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(
                registry, parsed, ID_EXPR, FROM_SQL,
                basePredicates, baseParams, DEFAULT_ORDER_BY, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        return PageView.of(idPage.total(), idPage.page(), idPage.size(),
                toViews(TableFilterOrderSupport.orderedByIds(
                        idPage.rows(), employeeMapper.selectBatchIds(idPage.rows()),
                        PersonnelEmployeeEntity::getId)));
    }

    /** 交叉分面聚合 (共享主列表基础谓词与组织数据范围)。 */
    public TableFacetResult facets(String keyword, Long departmentId, List<Integer> workStatuses,
            Integer workType, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = flowFilterRegistry.employeesRegistry();
        tableFilterGate.validateFacetCol(PersonnelConstants.KEY_EMPLOYEES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                PersonnelConstants.KEY_EMPLOYEES, registry, colFilters, sortKey, sortDir);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = buildBasePredicates(keyword, departmentId, workStatuses,
                workType, visible, baseParams);
        return tableFilterGate.queryFacets(PersonnelConstants.KEY_EMPLOYEES, registry, parsed,
                facetCol, facetKw, limit, FROM_SQL, basePredicates, baseParams);
    }

    public EmployeeDetailView detail(Long id) {
        PersonnelEmployeeEntity e = PersonnelErrorCode.EMPLOYEE_NOT_FOUND.require(findOrNull(id));
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        if (visible != null && !visible.contains(e.getId())) {
            throw PersonnelErrorCode.EMPLOYEE_NOT_FOUND.of();
        }
        Optional<PersonnelLeaveEntity> latestLeave = latestLeaveOf(e.getId());
        Long pendingTransferId = pendingTransferOf(e.getId());
        return new EmployeeDetailView(toView(e),
                latestLeave.map(l -> PersonnelMapping.leaveView(l, e.getEmpName())).orElse(null),
                pendingTransferId != null, pendingTransferId);
    }

    public List<EmployeeStatusCountView> statusStats() {
        Map<Integer, Long> counts = employeeMapper.countByStatus().stream()
                .collect(Collectors.toMap(PersonnelEmployeeMapper.StatusCountRow::workStatus,
                        PersonnelEmployeeMapper.StatusCountRow::cnt));
        return WorkStatusEnum.statsValues().stream()
                .map(v -> new EmployeeStatusCountView(v.code(), v.text(), counts.getOrDefault(v.code(), 0L)))
                .toList();
    }

    public PersonnelEmployeeEntity findOrNull(Long id) {
        return id == null ? null : employeeMapper.selectById(id);
    }

    public Long findIdBySysUserId(Long sysUserId) {
        if (sysUserId == null) {
            return null;
        }
        PersonnelEmployeeEntity e = employeeMapper.selectOne(
                Wrappers.<PersonnelEmployeeEntity>lambdaQuery()
                        .eq(PersonnelEmployeeEntity::getSysUserId, sysUserId)
                        .last(PersonnelConstants.SQL_LIMIT_ONE));
        return e == null ? null : e.getId();
    }

    public List<EmployeeView> toViews(List<PersonnelEmployeeEntity> entities) {
        Map<Long, String> departmentNames = departmentQueryService.nameById();
        Map<Long, String> positionNames = positionNames();
        Map<Long, PersonnelLeaveEntity> leaves = latestLeaves(entities);
        return entities.stream()
                .map(e -> PersonnelMapping.employeeView(e,
                        departmentNames.get(e.getDepartmentId()),
                        positionNames.get(e.getPositionId()), leaves.get(e.getId())))
                .toList();
    }

    private static List<String> buildBasePredicates(String keyword, Long departmentId,
            List<Integer> workStatuses, Integer workType, Set<Long> visible,
            Map<String, Object> params) {
        List<String> predicates = new ArrayList<>();
        predicates.add("e.deleted = false");
        if (visible != null) {
            predicates.add("e.id IN (:base_scope_ids)");
            params.put("base_scope_ids", visible);
        }
        if (departmentId != null) {
            predicates.add("e.department_id = :base_dept_id");
            params.put("base_dept_id", departmentId);
        }
        if (!CollectionUtils.isEmpty(workStatuses)) {
            predicates.add("e.work_status IN (:base_work_statuses)");
            params.put("base_work_statuses", workStatuses);
        }
        if (workType != null) {
            predicates.add("e.work_type = :base_work_type");
            params.put("base_work_type", workType);
        }
        String trimmed = OaTexts.trim(keyword);
        if (OaTexts.hasText(trimmed)) {
            params.put("base_kw", "%" + TableFilterSqlSupport.escapeLike(
                    trimmed.toLowerCase(Locale.ROOT)) + "%");
            predicates.add("(LOWER(COALESCE(e.emp_name, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(e.emp_no, '')) LIKE :base_kw ESCAPE '\\'"
                    + " OR LOWER(COALESCE(e.mobile, '')) LIKE :base_kw ESCAPE '\\')");
        }
        return predicates;
    }

    private Map<Long, PersonnelLeaveEntity> latestLeaves(List<PersonnelEmployeeEntity> entities) {
        List<Long> ids = entities.stream().map(PersonnelEmployeeEntity::getId).toList();
        if (ids.isEmpty()) {
            return Map.of();
        }
        return leaveMapper.selectList(Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .in(PersonnelLeaveEntity::getEmployeeId, ids)
                        .orderByDesc(PersonnelLeaveEntity::getId))
                .stream()
                .collect(Collectors.toMap(PersonnelLeaveEntity::getEmployeeId, l -> l, (a, b) -> a));
    }

    public EmployeeView toView(PersonnelEmployeeEntity entity) {
        return toViews(List.of(entity)).get(0);
    }

    public Map<Long, String> positionNames() {
        return refMapper.positions().stream()
                .collect(Collectors.toMap(PersonnelRefMapper.PositionRow::id,
                        p -> OaTexts.text(p.name()), (a, b) -> a));
    }

    public Map<Long, String> departmentNames() {
        return departmentQueryService.nameById();
    }

    public Optional<PersonnelLeaveEntity> latestLeaveOf(Long employeeId) {
        return leaveMapper.selectList(Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .eq(PersonnelLeaveEntity::getEmployeeId, employeeId)
                        .orderByDesc(PersonnelLeaveEntity::getId))
                .stream().findFirst();
    }

    public LocalDate confirmedLeaveDateOf(Long employeeId) {
        PersonnelLeaveEntity leave = leaveMapper.selectOne(
                Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                        .eq(PersonnelLeaveEntity::getEmployeeId, employeeId)
                        .eq(PersonnelLeaveEntity::getConfirmStatus, PersonnelConstants.LEAVE_CONFIRMED)
                        .orderByDesc(PersonnelLeaveEntity::getLeaveDate)
                        .orderByDesc(PersonnelLeaveEntity::getId)
                        .last(PersonnelConstants.SQL_LIMIT_ONE));
        return leave == null ? null : leave.getLeaveDate();
    }

    public boolean hasPendingTransfer(Long employeeId) {
        return pendingTransferOf(employeeId) != null;
    }

    public Long pendingTransferOf(Long employeeId) {
        return transferMapper.selectList(Wrappers.<PersonnelTransferEntity>lambdaQuery()
                        .eq(PersonnelTransferEntity::getEmployeeId, employeeId)
                        .eq(PersonnelTransferEntity::getStatus, PersonnelConstants.TRANSFER_PENDING)
                        .orderByDesc(PersonnelTransferEntity::getId))
                .stream().findFirst().map(PersonnelTransferEntity::getId).orElse(null);
    }

    public boolean hasPendingLeave(Long employeeId) {
        return leaveMapper.selectCount(Wrappers.<PersonnelLeaveEntity>lambdaQuery()
                .eq(PersonnelLeaveEntity::getEmployeeId, employeeId)
                .eq(PersonnelLeaveEntity::getConfirmStatus, PersonnelConstants.LEAVE_PENDING)) > 0;
    }

    public LeaveView toLeaveView(PersonnelLeaveEntity slip, String employeeName) {
        return PersonnelMapping.leaveView(slip, employeeName);
    }

    public TransferView toTransferView(PersonnelTransferEntity slip,
            PersonnelEmployeeEntity employee, Map<Long, String> departmentNames,
            Map<Long, String> positionNames) {
        return PersonnelMapping.transferView(slip, employee.getEmpName(),
                departmentNames.get(slip.getNewDepartmentId()),
                positionNames.get(slip.getNewPositionId()));
    }
}
