package com.jc.oa.hros.personnel.controller;

import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.org.util.OrgIdUtils;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.dto.CareersReadResult;
import com.jc.oa.hros.personnel.dto.HistoryReadResult;
import com.jc.oa.hros.personnel.dto.LeaveReasonsReadResult;
import com.jc.oa.hros.personnel.dto.OnLeaveReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelDepartureStatsReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelLedgerReadResult;
import com.jc.oa.hros.personnel.dto.PersonnelProbationStatsReadResult;
import com.jc.oa.hros.personnel.dto.ProbationsReadResult;
import com.jc.oa.hros.personnel.dto.RecycleReadResult;
import com.jc.oa.hros.personnel.dto.TransfersReadResult;
import com.jc.oa.hros.personnel.service.PersonnelCareerHistoryQueryService;
import com.jc.oa.hros.personnel.service.PersonnelFlowQueryService;
import com.jc.oa.hros.personnel.service.PersonnelFlowStatsQueryService;
import com.jc.oa.hros.personnel.service.PersonnelLedgerQueryService;
import com.jc.oa.hros.personnel.util.PersonnelFilterUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 人事流程读端点: 异动记录 / 待离职 / 离职原因字典 / 回收站 / 人事动态 / 任职记录 / 试用到期提醒 / 异动台账。
 */
@Tag(name = "人事-流程", description = "入转调离流程读面 (读)")
@RestController
@RequestMapping("/api/personnel")
@RequiredArgsConstructor
public class PersonnelFlowReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PersonnelFlowQueryService queryService;
    private final PersonnelCareerHistoryQueryService careerHistoryQueryService;
    private final PersonnelFlowStatsQueryService statsQueryService;
    private final PersonnelLedgerQueryService ledgerQueryService;

    @GetMapping("/transfer/records")
    @Operation(summary = "异动记录分页")
    public ApiResult<TransfersReadResult> transfers(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String taskStatus,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_TRANSFERS,
                queryService.transfersPage(OrgIdUtils.parseOrNull(employeeId),
                        PersonnelFilterUtils.parseStatusOrNull(taskStatus),
                        colFilters, sortKey, sortDir, page, size),
                roles.current(), TransfersReadResult::new));
    }

    @GetMapping("/transfer/records/facets")
    @Operation(summary = "异动记录列交叉分面")
    public ApiResult<TransfersReadResult> transferFacets(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String taskStatus,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_TRANSFERS,
                queryService.transferFacets(OrgIdUtils.parseOrNull(employeeId),
                        PersonnelFilterUtils.parseStatusOrNull(taskStatus),
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), TransfersReadResult::new));
    }

    @GetMapping("/leave/on-leave-list")
    @Operation(summary = "待离职列表")
    public ApiResult<OnLeaveReadResult> onLeaveList(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_ON_LEAVE,
                queryService.onLeavePage(keyword, colFilters, sortKey, sortDir, page, size),
                roles.current(), OnLeaveReadResult::new));
    }

    @GetMapping("/leave/on-leave-list/facets")
    @Operation(summary = "待离职列表列交叉分面")
    public ApiResult<OnLeaveReadResult> onLeaveFacets(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_ON_LEAVE,
                queryService.onLeaveFacets(keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), OnLeaveReadResult::new));
    }

    @GetMapping("/leave/reasons")
    @Operation(summary = "离职原因字典")
    public ApiResult<LeaveReasonsReadResult> leaveReasons() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_LEAVE_REASONS,
                queryService.leaveReasons(), roles.current(), LeaveReasonsReadResult::new));
    }

    @GetMapping("/recycle")
    @Operation(summary = "员工回收站分页")
    public ApiResult<RecycleReadResult> recycle(
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_RECYCLE,
                queryService.recyclePage(colFilters, sortKey, sortDir, page, size),
                roles.current(), RecycleReadResult::new));
    }

    @GetMapping("/recycle/facets")
    @Operation(summary = "员工回收站列交叉分面")
    public ApiResult<RecycleReadResult> recycleFacets(
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_RECYCLE,
                queryService.recycleFacets(colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), RecycleReadResult::new));
    }

    @GetMapping("/employee/hr-history")
    @Operation(summary = "人事动态分页")
    public ApiResult<HistoryReadResult> hrHistory(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_HISTORY,
                careerHistoryQueryService.historiesPage(OrgIdUtils.parseOrNull(employeeId),
                        keyword, colFilters, sortKey, sortDir, page, size),
                roles.current(), HistoryReadResult::new));
    }

    @GetMapping("/employee/hr-history/facets")
    @Operation(summary = "人事动态列交叉分面")
    public ApiResult<HistoryReadResult> hrHistoryFacets(
            @RequestParam(required = false) String employeeId,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_HISTORY,
                careerHistoryQueryService.historyFacets(OrgIdUtils.parseOrNull(employeeId),
                        keyword, colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), HistoryReadResult::new));
    }

    @GetMapping("/employee/careers")
    @Operation(summary = "员工任职记录")
    public ApiResult<CareersReadResult> careers(
            @RequestParam(required = false) String id,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_CAREERS,
                careerHistoryQueryService.careers(OrgIdUtils.parseOrNull(id),
                        colFilters, sortKey, sortDir),
                roles.current(), CareersReadResult::new));
    }

    @GetMapping("/employee/careers/facets")
    @Operation(summary = "员工任职记录列交叉分面")
    public ApiResult<CareersReadResult> careerFacets(
            @RequestParam(required = false) String id,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_CAREERS,
                careerHistoryQueryService.careerFacets(OrgIdUtils.parseOrNull(id),
                        colFilters, sortKey, sortDir, facetCol, facetKw, limit),
                roles.current(), CareersReadResult::new));
    }

    @GetMapping("/employee/probations")
    @Operation(summary = "试用到期提醒")
    public ApiResult<ProbationsReadResult> probations(
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_PROBATIONS,
                careerHistoryQueryService.probations(colFilters, sortKey, sortDir),
                roles.current(), ProbationsReadResult::new));
    }

    @GetMapping("/employee/probations/facets")
    @Operation(summary = "试用到期提醒列交叉分面")
    public ApiResult<ProbationsReadResult> probationFacets(
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_PROBATIONS,
                careerHistoryQueryService.probationFacets(colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), ProbationsReadResult::new));
    }

    @GetMapping("/transfer/ledger")
    @Operation(summary = "异动台账分页")
    public ApiResult<PersonnelLedgerReadResult> ledger(
            @RequestParam String tab,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false, defaultValue = "1") long page,
            @RequestParam(required = false, defaultValue = "20") long size) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_TRANSFER_LEDGER,
                ledgerQueryService.ledgerPage(tab, keyword, colFilters, sortKey, sortDir,
                        page, size),
                roles.current(), PersonnelLedgerReadResult::new));
    }

    @GetMapping("/transfer/ledger/facets")
    @Operation(summary = "异动台账列交叉分面")
    public ApiResult<PersonnelLedgerReadResult> ledgerFacets(
            @RequestParam String tab,
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String colFilters,
            @RequestParam(required = false) String sortKey,
            @RequestParam(required = false) String sortDir,
            @RequestParam(required = false) String facetCol,
            @RequestParam(required = false) String facetKw,
            @RequestParam(required = false) Integer limit) {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_TRANSFER_LEDGER,
                ledgerQueryService.ledgerFacets(tab, keyword, colFilters, sortKey, sortDir,
                        facetCol, facetKw, limit),
                roles.current(), PersonnelLedgerReadResult::new));
    }

    @GetMapping("/employee/probation-stats")
    @Operation(summary = "转正四计数卡")
    public ApiResult<PersonnelProbationStatsReadResult> probationStats() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_PROBATION_STATS,
                statsQueryService.probationStats(), roles.current(),
                PersonnelProbationStatsReadResult::new));
    }

    @GetMapping("/leave/departure-stats")
    @Operation(summary = "离职五计数卡")
    public ApiResult<PersonnelDepartureStatsReadResult> departureStats() {
        return ApiResult.ok(gate.page(PersonnelConstants.KEY_DEPARTURE_STATS,
                statsQueryService.departureStats(), roles.current(),
                PersonnelDepartureStatsReadResult::new));
    }
}
