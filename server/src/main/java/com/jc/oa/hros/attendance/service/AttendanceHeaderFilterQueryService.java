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
import com.jc.oa.hros.attendance.dto.AttendanceDailyView;
import com.jc.oa.hros.attendance.dto.AttendanceGroupView;
import com.jc.oa.hros.attendance.dto.AttendancePunchView;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import com.jc.oa.hros.attendance.mapper.AttendanceDailyMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceEmployeeRefMapper.EmployeeRow;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMapper;
import com.jc.oa.hros.attendance.mapper.AttendanceGroupMemberMapper;
import com.jc.oa.hros.attendance.mapper.AttendancePunchMapper;
import com.jc.oa.hros.attendance.mapping.AttendanceMapping;
import com.jc.oa.hros.attendance.service.support.AttendanceEmployeeSource;
import com.jc.oa.hros.attendance.service.support.AttendanceQueryPageSupport;
import com.jc.oa.hros.datascope.OrgDataScopeService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 考勤组/打卡流水/日汇总表头筛选、排序与交叉分面读服务 (总部与基地考勤组共用)。
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class AttendanceHeaderFilterQueryService {

    private final AttendanceGroupMapper groupMapper;
    private final AttendanceGroupMemberMapper memberMapper;
    private final AttendancePunchMapper punchMapper;
    private final AttendanceDailyMapper dailyMapper;
    private final AttendanceEmployeeSource employeeSource;
    private final AttendanceCalendarService calendarService;
    private final OrgDataScopeService dataScope;
    private final AttendanceFilterRegistry filterRegistry;
    private final TableFilterGate tableFilterGate;

    /** 考勤组分页 (总部 baseId=null, 基地 baseId!=null)。 */
    public PageView<AttendanceGroupView> groupPage(Long baseId, String readKey,
            boolean includeCreatedAt, String keyword, Boolean enabled,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        TableFilterRegistry registry = filterRegistry.groups(includeCreatedAt);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                readKey, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.groupPredicates(
                baseId, keyword, enabled, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "g.id",
                AttendanceFilterRegistry.GROUP_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.GROUP_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceGroupEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), groupMapper.selectBatchIds(idPage.rows()), AttendanceGroupEntity::getId);
        Map<Long, Long> counts = memberMapper.countByGroup().stream().collect(Collectors.toMap(
                AttendanceGroupMemberMapper.GroupCountRow::groupId,
                AttendanceGroupMemberMapper.GroupCountRow::cnt, (a, b) -> a));
        Map<Long, AttendanceShiftEntity> shifts = calendarService.shiftsOfGroups(records).stream()
                .collect(Collectors.toMap(AttendanceShiftEntity::getId, s -> s, (a, b) -> a));
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), records.stream()
                .map(g -> AttendanceMapping.groupView(g, counts.getOrDefault(g.getId(), 0L),
                        shifts.get(g.getShiftId())))
                .toList());
    }

    /** 考勤组交叉分面。 */
    public TableFacetResult groupFacets(Long baseId, String readKey, boolean includeCreatedAt,
            String keyword, Boolean enabled, String colFilters, String sortKey, String sortDir,
            String facetCol, String facetKw, Integer limit) {
        TableFilterRegistry registry = filterRegistry.groups(includeCreatedAt);
        tableFilterGate.validateFacetCol(readKey, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                readKey, registry, colFilters, sortKey, sortDir);
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.groupPredicates(
                baseId, keyword, enabled, baseParams);
        return tableFilterGate.queryFacets(readKey, registry, parsed, facetCol, facetKw, limit,
                AttendanceFilterRegistry.GROUP_FROM, basePredicates, baseParams);
    }

    /** 打卡流水分页。 */
    public PageView<AttendancePunchView> punchPage(Long employeeId, String from, String to,
            String colFilters, String sortKey, String sortDir, long page, long size) {
        Page<AttendancePunchEntity> paging = PageSupport.of(page, size);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.punches(visible);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_PUNCHES, registry, colFilters, sortKey, sortDir);
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.punchPredicates(
                employeeId, from, to, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "p.id",
                AttendanceFilterRegistry.PUNCH_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.PUNCH_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendancePunchEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), punchMapper.selectBatchIds(idPage.rows()), AttendancePunchEntity::getId);
        Map<Long, String> names = employeeNames();
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), records.stream()
                .map(p -> AttendanceMapping.punchView(p, names.get(p.getEmployeeId())))
                .toList());
    }

    /** 打卡流水交叉分面 (limit <= 200 截断)。 */
    public TableFacetResult punchFacets(Long employeeId, String from, String to,
            String colFilters, String sortKey, String sortDir, String facetCol,
            String facetKw, Integer limit) {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.punches(visible);
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_PUNCHES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_PUNCHES, registry, colFilters, sortKey, sortDir);
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.punchPredicates(
                employeeId, from, to, visible, baseParams);
        return tableFilterGate.queryFacets(AttendanceConstants.KEY_PUNCHES, registry, parsed,
                facetCol, facetKw, limit, AttendanceFilterRegistry.PUNCH_FROM, basePredicates, baseParams);
    }

    /** 日汇总分页。 */
    public PageView<AttendanceDailyView> dailyPage(Long employeeId, Long status, String from,
            String to, String colFilters, String sortKey, String sortDir, long page, long size) {
        Page<AttendanceDailyEntity> paging = PageSupport.of(page, size);
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.dailies(visible);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_DAILIES, registry, colFilters, sortKey, sortDir);
        if (visible != null && visible.isEmpty()) {
            return PageView.of(0, paging.getCurrent(), paging.getSize(), List.of());
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.dailyPredicates(
                employeeId, status, from, to, visible, baseParams);
        PageView<Long> idPage = tableFilterGate.queryPagedIds(registry, parsed, "d.id",
                AttendanceFilterRegistry.DAILY_FROM, basePredicates, baseParams,
                AttendanceQueryPageSupport.DAILY_DEFAULT_ORDER, page, size);
        if (idPage.rows().isEmpty()) {
            return PageView.of(idPage.total(), idPage.page(), idPage.size(), List.of());
        }
        List<AttendanceDailyEntity> records = TableFilterOrderSupport.orderedByIds(
                idPage.rows(), dailyMapper.selectBatchIds(idPage.rows()), AttendanceDailyEntity::getId);
        Map<Long, String> names = employeeNames();
        Map<Long, String> groupNames = groupNameMap(records.stream()
                .map(AttendanceDailyEntity::getGroupId).distinct().toList());
        return PageView.of(idPage.total(), idPage.page(), idPage.size(), records.stream()
                .map(d -> AttendanceMapping.dailyView(d, names.get(d.getEmployeeId()),
                        groupNames.get(d.getGroupId())))
                .toList());
    }

    /** 日汇总交叉分面 (limit <= 200 截断)。 */
    public TableFacetResult dailyFacets(Long employeeId, Long status, String from, String to,
            String colFilters, String sortKey, String sortDir, String facetCol,
            String facetKw, Integer limit) {
        Set<Long> visible = dataScope.visibleEmployeeIdsOrNull();
        TableFilterRegistry registry = filterRegistry.dailies(visible);
        tableFilterGate.validateFacetCol(AttendanceConstants.KEY_DAILIES, registry, facetCol);
        TableFilterParams parsed = tableFilterGate.parseAndValidate(
                AttendanceConstants.KEY_DAILIES, registry, colFilters, sortKey, sortDir);
        if (visible != null && visible.isEmpty()) {
            return new TableFacetResult(List.of(), 0, false);
        }
        Map<String, Object> baseParams = new LinkedHashMap<>();
        List<String> basePredicates = AttendanceQueryPageSupport.dailyPredicates(
                employeeId, status, from, to, visible, baseParams);
        return tableFilterGate.queryFacets(AttendanceConstants.KEY_DAILIES, registry, parsed,
                facetCol, facetKw, limit, AttendanceFilterRegistry.DAILY_FROM, basePredicates, baseParams);
    }

    private Map<Long, String> employeeNames() {
        return employeeSource.activeEmployees().stream().collect(
                Collectors.toMap(EmployeeRow::employeeId, EmployeeRow::empName, (a, b) -> a));
    }

    private Map<Long, String> groupNameMap(List<Long> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }
        return groupMapper.selectBatchIds(ids).stream().collect(
                Collectors.toMap(AttendanceGroupEntity::getId, AttendanceGroupEntity::getName, (a, b) -> a));
    }
}
