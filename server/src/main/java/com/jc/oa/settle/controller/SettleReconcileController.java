package com.jc.oa.settle.controller;

import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileEntitySummaryReadResult;
import com.jc.oa.settle.dto.ReconcileExportRequest;
import com.jc.oa.settle.dto.ReconcileLedgerDetailReadResult;
import com.jc.oa.settle.dto.ReconcileLedgerReadResult;
import com.jc.oa.settle.service.SettleReconcileDetailQueryService;
import com.jc.oa.settle.service.SettleReconcileEntityQueryService;
import com.jc.oa.settle.service.SettleReconcileExportService;
import com.jc.oa.settle.service.SettleReconcileLedgerQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.core.io.Resource;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 项目月度对账台账与来源下钻读端点 (reconcile ticket 08; 全部经 ReadGate 出壳 {rows, hiddenColumns}):
 * GET /api/reconcileLedger (项目×月台账行, scope=serverFiltered 按项目页签权限点裁行, 供应商整键不发);
 * GET /api/reconcileLedgerDetail (行下钻, 与列表共用读键 reconcileLedger, 同一权限/范围/脱敏);
 * GET /api/reconcileEntitySummary (开票主体×打款主体独立汇总, scope=serverFiltered 服务内按项目页签裁项目, 供应商整键不发);
 * POST /api/reconcile/export (对账看板导出: 与页面同筛选/同读闸范围/同字段脱敏, 二进制 xlsx 直出)。
 */
@Tag(name = "结算对账", description = "项目月度对账台账、来源下钻与开票/打款主体汇总 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SettleReconcileController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final SettleReconcileLedgerQueryService ledgerQueryService;
    private final SettleReconcileDetailQueryService detailQueryService;
    private final SettleReconcileEntityQueryService entityQueryService;
    private final SettleReconcileExportService exportService;

    @GetMapping("/reconcileLedger")
    @Operation(summary = "项目月度对账台账行集",
            description = "读键 reconcileLedger (scope=serverFiltered 按项目页签权限点裁行; 供应商整键不发); "
                    + "from/to/month 期间, project/customer/industry/tag/owner 及 invoicingEntity/payerEntity/"
                    + "supplier/accountingState 独立筛选; "
                    + "五项金额按各自归月合并, 缺少客户结算未结算, 余额取月末")
    public ApiResult<ReconcileLedgerReadResult> reconcileLedger(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String industry,
            @RequestParam(required = false) String tag,
            @RequestParam(required = false) String owner,
            @RequestParam(required = false) String invoicingEntity,
            @RequestParam(required = false) String payerEntity,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String accountingState) {
        return ApiResult.ok(gate.pageByProjectTabs(SettleReconcileConstants.KEY_LEDGER,
                ledgerQueryService.ledger(from, to, month, project, customer, industry, tag, owner,
                        invoicingEntity, payerEntity, supplier, accountingState),
                roles.current(), pointGate, ReconcileLedgerReadResult::new));
    }

    @GetMapping("/reconcileLedgerDetail")
    @Operation(summary = "台账行来源下钻",
            description = "与列表共用读键 reconcileLedger; 返回客户结算期与计价依据/销项发票与开票主体/应收单与到账记录/"
                    + "供应商申请执行明细/结算单/打款主体/付款流水及统一业务时间线; 非金额角色不出客户侧分节")
    public ApiResult<ReconcileLedgerDetailReadResult> reconcileLedgerDetail(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.pageByProjectTabs(SettleReconcileConstants.KEY_LEDGER,
                detailQueryService.detail(project, month), roles.current(), pointGate,
                ReconcileLedgerDetailReadResult::new));
    }

    @GetMapping("/reconcileEntitySummary")
    @Operation(summary = "开票主体与打款主体独立汇总",
            description = "读键 reconcileEntitySummary (scope=serverFiltered; 服务内按角色裁项目范围, 供应商整键不发); "
                    + "byInvoicingEntity 按销项发票 seller_name/税号归集; byPayerEntity 按申请/结算单 payer_name 归集")
    public ApiResult<ReconcileEntitySummaryReadResult> reconcileEntitySummary(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String invoicingEntity,
            @RequestParam(required = false) String payerEntity) {
        return ApiResult.ok(gate.page(SettleReconcileConstants.KEY_ENTITY_SUMMARY,
                entityQueryService.entitySummary(from, to, month, project, customer, invoicingEntity,
                        payerEntity),
                roles.current(), ReconcileEntitySummaryReadResult::new));
    }

    @RequiresPoint(SettleReconcileConstants.EXPORT_POINT)
    @PostMapping("/reconcile/export")
    @Operation(summary = "导出对账看板当前筛选结果 xlsx",
            description = "写点 reconcile.export; 服务端复用 reconcileLedger 读闸 (项目范围裁行 + 字段脱敏) 与 "
                    + "settleSupplierBalances 权限; 四 sheet 月度趋势/客户汇总/供应商汇总/项目明细, "
                    + "隐藏列不入表头/行/合计; 二进制直出不走 envelope")
    public ResponseEntity<Resource> reconcileExport(@RequestBody ReconcileExportRequest req) {
        SettleReconcileExportService.ExportFile file = exportService.export(req);
        return DownloadSupport.attachment(file.bytes(), file.fileName(),
                MediaType.APPLICATION_OCTET_STREAM);
    }
}
