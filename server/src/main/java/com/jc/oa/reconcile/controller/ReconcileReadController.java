package com.jc.oa.reconcile.controller;

import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffsReadResult;
import com.jc.oa.reconcile.service.ReconcileDiffQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 逐票结算开票差异读端点 (ticket 07; 经 ReadGate pageByProjectTabs 出壳 {rows, hiddenColumns}):
 * GET /api/reconInvoiceDiffs —— 读键 reconInvoiceDiffs (scope=serverFiltered 按项目页签权限点裁行, 供应商整键不发).
 */
@Tag(name = "项目对账", description = "逐票结算开票差异核对状态与确认快照 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ReconcileReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final ReconcileDiffQueryService queryService;

    @GetMapping("/reconInvoiceDiffs")
    @Operation(summary = "逐票结算开票差异行集",
            description = "读键 reconInvoiceDiffs: 每张销项发票核对状态 (待关联结算/一致/待确认/已确认) 与"
                    + "异常处理进度 (待办/待处理/处理中/已确认/已解决/空); 非金额身份返回空行")
    public ApiResult<ReconInvoiceDiffsReadResult> reconInvoiceDiffs(
            @RequestParam(required = false) String invoice,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String checkStatus,
            @RequestParam(required = false) String progressStatus) {
        RoleView role = roles.current();
        return ApiResult.ok(gate.pageByProjectTabs(ReconcileConstants.KEY_DIFFS,
                queryService.rows(invoice, project, checkStatus, progressStatus, role), role,
                pointGate, ReconInvoiceDiffsReadResult::new));
    }
}
