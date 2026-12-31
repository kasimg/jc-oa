package com.jc.oa.ar.controller;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.CustMapReadResult;
import com.jc.oa.ar.dto.InvoicesReadResult;
import com.jc.oa.ar.dto.ReceiptsReadResult;
import com.jc.oa.ar.dto.ReceivablesReadResult;
import com.jc.oa.ar.service.ArQueryService;
import com.jc.oa.ar.service.ArReceiptQueryService;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * AR 域读端点 (B5, bootstrap 退役): GET /api/receivables、GET /api/invoices、GET /api/custMap ——
 * 键名 = readKey = 现 policy 键, 经 {@link ReadGate} 过闸出壳 {rows, hiddenColumns};
 * receivables/invoices/receipts 切 serverFiltered，按 {@code ProjectTabScopeRules} 裁行；
 * custMap 切 serverFiltered，按显式权限点 {@code act:customer.map.view} 控制。
 */
@Tag(name = "AR 域", description = "应收/发票/客户结算单映射 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ArReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final ArQueryService arQueryService;
    private final ArReceiptQueryService receiptQueryService;

    @GetMapping("/receivables")
    @Operation(summary = "应收行集",
            description = "ReadGate pageByProjectTabs (scope=serverFiltered 按项目页签权限点裁行) + 行直发; "
                    + "fieldAcl 序列化期 hide 照常生效 (customerShort 为 Q-C 显示格, VISIBLE 默认)")
    public ApiResult<ReceivablesReadResult> receivables() {
        return ApiResult.ok(gate.pageByProjectTabs(ArConstants.KEY_RECEIVABLES,
                arQueryService.listRows(), roles.current(), pointGate, ReceivablesReadResult::new));
    }

    @GetMapping("/invoices")
    @Operation(summary = "发票行集",
            description = "ReadGate pageByProjectTabs (scope=serverFiltered 按项目页签权限点裁行); "
                    + "customerShort 销项=客户简称/进项恒空串")
    public ApiResult<InvoicesReadResult> invoices() {
        return ApiResult.ok(gate.pageByProjectTabs(ArConstants.KEY_INVOICES,
                arQueryService.invoices(), roles.current(), pointGate, InvoicesReadResult::new));
    }

    @GetMapping("/custMap")
    @Operation(summary = "客户结算单映射行集",
            description = "serverFiltered 显式权限点控制 (act:customer.map.view, 无点返回空集; "
                    + "supplier 由 denyBases 整键不发); 行内 customerShort 为 Q-C 显示格 (汇总名=客户简称)")
    public ApiResult<CustMapReadResult> custMap() {
        return ApiResult.ok(gate.page(ArConstants.KEY_CUST_MAP,
                arQueryService.custMapForCurrent(), roles.current(), CustMapReadResult::new));
    }

    @GetMapping("/receipts")
    @Operation(summary = "客户回款到账记录行集",
            description = "ReadGate pageByProjectTabs (scope=serverFiltered 按项目页签权限点裁行); "
                    + "project/customer/receivable/from/to/month 筛选; 按实际到账日倒序")
    public ApiResult<ReceiptsReadResult> receipts(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String receivable,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.pageByProjectTabs(ArConstants.KEY_RECEIPTS,
                receiptQueryService.rows(project, customer, receivable, from, to, month),
                roles.current(), pointGate, ReceiptsReadResult::new));
    }
}
