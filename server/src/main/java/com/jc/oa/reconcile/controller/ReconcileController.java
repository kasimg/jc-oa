package com.jc.oa.reconcile.controller;

import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.reconcile.ReconcileConstants;
import com.jc.oa.reconcile.dto.ReconConfirmRequest;
import com.jc.oa.reconcile.dto.ReconExplainRequest;
import com.jc.oa.reconcile.dto.ReconInvoiceDiffView;
import com.jc.oa.reconcile.dto.ReconRecheckRequest;
import com.jc.oa.reconcile.service.ReconcileDiffActionWriteService;
import com.jc.oa.reconcile.service.ReconcileDiffRecheckWriteService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 逐票结算开票差异写端点 (ticket 07):
 *   POST /api/reconcile/diff-explain  商务/财务填写差异说明 (待确认→处理中);
 *   POST /api/reconcile/diff-confirm  财务按权限最终确认差异 (校验核对依据版本, 过期提示重新核对);
 *   POST /api/reconcile/diff-recheck  按当前单据/关联/金额重新核对 (商务/财务).
 * 差异不阻断开票/收款/付款; 确认不改账、不核销、不新增审批链。HTTP 恒 200, 业务失败走 envelope code。
 */
@Tag(name = "项目对账", description = "逐票结算开票差异核对、差异说明与财务确认")
@RestController
@RequestMapping("/api/reconcile")
@RequiredArgsConstructor
public class ReconcileController {

    private final ReconcileDiffActionWriteService actionService;
    private final ReconcileDiffRecheckWriteService recheckService;

    @RequiresPoint(ReconcileConstants.EXPLAIN_POINT)
    @PostMapping("/diff-explain")
    @Operation(summary = "填写结算开票差异说明",
            description = "商务或财务补充差异说明: 核对状态保持待确认, 异常处理进度转处理中; 依据已变需先重新核对")
    public ApiResult<ReconInvoiceDiffView> diffExplain(@RequestBody ReconExplainRequest req) {
        return ApiResult.ok(actionService.explain(req));
    }

    @RequiresPoint(ReconcileConstants.CONFIRM_POINT)
    @PostMapping("/diff-confirm")
    @Operation(summary = "财务确认结算开票差异",
            description = "仅财务按授权最终确认: 校验核对依据版本 (过期拦截并提示查看最新内容重新核对), "
                    + "通过后写不可篡改确认快照; 不改账、不核销欠款")
    public ApiResult<ReconInvoiceDiffView> diffConfirm(@RequestBody ReconConfirmRequest req) {
        return ApiResult.ok(actionService.confirm(req));
    }

    @RequiresPoint({ReconcileConstants.EXPLAIN_POINT, ReconcileConstants.CONFIRM_POINT})
    @PostMapping("/diff-recheck")
    @Operation(summary = "重新核对逐票结算开票差异",
            description = "按当前发票版本/关联结算/金额重算并更新核对状态与依据版本, 返回最新差异行")
    public ApiResult<ReconInvoiceDiffView> diffRecheck(@RequestBody ReconRecheckRequest req) {
        return ApiResult.ok(recheckService.recheckRequired(req.invoiceId()));
    }
}
