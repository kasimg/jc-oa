package com.jc.oa.settle.controller;

import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.settle.dto.SettlePayableRowsReadResult;
import com.jc.oa.settle.dto.SettleSupplierBalancesReadResult;
import com.jc.oa.settle.service.SettlePayableRowsQueryService;
import com.jc.oa.settle.service.SettleSupplierBalancesQueryService;
import com.jc.oa.settle.service.SettleSupplierBalanceQuery;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 供应商应付/实付归月与三级余额读端点 (ticket 06; 全部经 ReadGate 过闸出壳 {rows, hiddenColumns}):
 * GET /api/settlePayableRows (项目×月应付/待结算/项目实付/未付清余额, scope=serverFiltered 按项目页签权限点裁行,
 * 供应商整键不发); GET /api/settleSupplierBalances (供应商×打款主体结算单未付余额/实际未付余额及组成,
 * 内部用户显式校验 {@code act:settle.balance.view}，供应商会话仍走 self 白名单)。
 */
@Tag(name = "结算对账", description = "供应商应付累计、整单付清归月、三级未付余额 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class SettlePayableController {

    private static final String POINT_SETTLE_BALANCE_VIEW = "act:settle.balance.view";

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final SettlePayableRowsQueryService payableRowsQueryService;
    private final SettleSupplierBalancesQueryService supplierBalancesQueryService;

    @GetMapping("/settlePayableRows")
    @Operation(summary = "项目×月供应商应付/实付/未付清行集",
            description = "读键 settlePayableRows (scope=serverFiltered 按项目页签权限点裁行; 供应商整键不发); "
                    + "from/to/month 期间、project/supplier/payer 筛选; 发生额按月归集, projectUnsettled 取月末余额")
    public ApiResult<SettlePayableRowsReadResult> settlePayableRows(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer) {
        return ApiResult.ok(gate.pageByProjectTabs(BootstrapKeys.SETTLE_PAYABLE_ROWS,
                payableRowsQueryService.payableRows(from, to, month, project, supplier, payer),
                roles.current(), pointGate, SettlePayableRowsReadResult::new));
    }

    @GetMapping("/settleSupplierBalances")
    @Operation(summary = "供应商×打款主体实际未付余额行集",
            description = "读键 settleSupplierBalances (scope=serverFiltered; 内部用户校验 act:settle.balance.view, "
                    + "供应商 self 白名单只下发本家); "
                    + "from/to/month 截至期末、supplier/payer 及项目/客户筛选; "
                    + "含未成单/已成单未打款/部分付款剩余组成与实际付款流水")
    public ApiResult<SettleSupplierBalancesReadResult> settleSupplierBalances(
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String payer,
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer) {
        RoleView role = roles.current();
        Object rows = role != null && !role.supplierSession() && !pointGate.holds(POINT_SETTLE_BALANCE_VIEW)
                ? null
                : supplierBalancesQueryService.supplierBalances(new SettleSupplierBalanceQuery(
                        from, to, month, supplier, payer, project, customer));
        return ApiResult.ok(gate.page(BootstrapKeys.SETTLE_SUPPLIER_BALANCES,
                rows, role, SettleSupplierBalancesReadResult::new));
    }
}
