package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BasePortalExpensesResult;
import com.jc.oa.baseoperating.dto.BasePortalOperatingLedgerResult;
import com.jc.oa.baseoperating.service.BasePortalExpenseQueryService;
import com.jc.oa.baseoperating.service.BasePortalExpenseQueryService.DualLineSnapshotView;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.AdjustmentRowView;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.CreateAdjustmentRequest;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.PortalExpenseRowView;
import com.jc.oa.baseoperating.service.BasePortalExpenseWriteService.SubmitApprovalRequest;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.security.ActorUtils;
import com.jc.oa.common.security.LoginPrincipal;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地门户「基地支出」与「经营台账」专用控制器（09 号工单）：
 * - GET  /api/base-portal/expenses
 * - POST /api/base-portal/expenses/submit-approval（硬拦截自营工资支出手动发起审批）
 * - GET  /api/base-portal/operating-ledger
 * - POST /api/base-portal/operating-ledger/adjustments（append-only 微调层，绝不改写原审批/实付表）
 */
@Tag(name = "基地门户-支出与经营台账", description = "固定 10 项分类双线隔离支出与经营台账接口")
@RestController
@RequestMapping("/api/base-portal")
@RequiredArgsConstructor
public class BasePortalExpenseController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BasePortalExpenseQueryService expenseQuery;
    private final BasePortalExpenseWriteService expenseWrite;

    @GetMapping("/expenses")
    @Operation(summary = "查询基地门户支出明细与双线汇总")
    public ApiResult<BasePortalExpensesResult> expenses(
            @RequestParam Long baseId,
            @RequestParam(required = false) String ym,
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) String kw) {
        DualLineSnapshotView snap = expenseQuery.loadDualLineSnapshot(baseId, ym, categoryName, kw);
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_EXPENSES, List.of(snap),
                roles.current(), BasePortalExpensesResult::new));
    }

    @PostMapping("/expenses/submit-approval")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "发起基地支出审批（仅 9 项可选，硬拦截自营工资支出）")
    public ApiResult<PortalExpenseRowView> submitApproval(@RequestBody SubmitApprovalRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        return ApiResult.ok(expenseWrite.submitExpenseApproval(
                req, actor.userId(), actor.nickname()));
    }

    @GetMapping("/operating-ledger")
    @Operation(summary = "查询基地门户经营台账双线汇总与微调追溯")
    public ApiResult<BasePortalOperatingLedgerResult> operatingLedger(
            @RequestParam Long baseId,
            @RequestParam(required = false) String ym,
            @RequestParam(required = false) String categoryName,
            @RequestParam(required = false) String kw) {
        DualLineSnapshotView snap = expenseQuery.loadDualLineSnapshot(baseId, ym, categoryName, kw);
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_PORTAL_OPERATING_LEDGER, List.of(snap),
                roles.current(), BasePortalOperatingLedgerResult::new));
    }

    @PostMapping("/operating-ledger/adjustments")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "追加第二条线经营微调（全部 10 项可选，append-only 必填原因）")
    public ApiResult<AdjustmentRowView> createAdjustment(@RequestBody CreateAdjustmentRequest req) {
        LoginPrincipal actor = ActorUtils.require();
        return ApiResult.ok(expenseWrite.createAdjustment(
                req, actor.userId(), actor.nickname()));
    }
}
