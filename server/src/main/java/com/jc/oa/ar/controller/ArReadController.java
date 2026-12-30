package com.jc.oa.ar.controller;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.CustMapReadResult;
import com.jc.oa.ar.dto.InvoicesReadResult;
import com.jc.oa.ar.dto.ReceiptsReadResult;
import com.jc.oa.ar.dto.ReceivablesReadResult;
import com.jc.oa.ar.service.ArQueryService;
import com.jc.oa.ar.service.ArReceiptQueryService;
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
 * 数据源与 {@link ArQueryService} 同一 QueryService (B1a 两口一源先例, B9b 聚合退役后为唯一读轨),
 *行裁/fieldAcl 语义与聚合同链零漂移 (ReadGateParityTest)。
 * custMap denyBases 已含 pm/employee (B4 词表钉), ReadGate 自动吃。
 */
@Tag(name = "AR 域", description = "应收/发票/客户结算单映射 (读)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class ArReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final ArQueryService arQueryService;
    private final ArReceiptQueryService receiptQueryService;

    @GetMapping("/receivables")
    @Operation(summary = "应收行集",
            description = "ReadGate 过闸 (readAcl/mine scope 行裁) + 行直发; 行包 B5 砍 4 零消费死键 "
                    + "(remark/logs/dunLogs/settleFiles); fieldAcl 序列化期 hide 照常生效 "
                    + "(customerShort 为 Q-C 显示格, VISIBLE 默认)")
    public ApiResult<ReceivablesReadResult> receivables() {
        return ApiResult.ok(gate.page(ArConstants.KEY_RECEIVABLES,
                arQueryService.listRows(), roles.current(), ReceivablesReadResult::new));
    }

    @GetMapping("/invoices")
    @Operation(summary = "发票行集",
            description = "ReadGate 过闸 (mine scope 行裁); 行 10 键全活零可砍 (进项全键被结算单合成行消费); "
                    + "customerShort 销项=客户简称/进项恒空串")
    public ApiResult<InvoicesReadResult> invoices() {
        return ApiResult.ok(gate.page(ArConstants.KEY_INVOICES,
                arQueryService.invoices(), roles.current(), InvoicesReadResult::new));
    }

    @GetMapping("/custMap")
    @Operation(summary = "客户结算单映射行集",
            description = "ReadGate 过闸 (denyBases[employee,pm] 整键不发, B4 词表钉); 行内 customerShort "
                    + "为 Q-C 显示格 (汇总名=客户简称)")
    public ApiResult<CustMapReadResult> custMap() {
        return ApiResult.ok(gate.page(ArConstants.KEY_CUST_MAP,
                arQueryService.custMap(), roles.current(), CustMapReadResult::new));
    }

    @GetMapping("/receipts")
    @Operation(summary = "客户回款到账记录行集",
            description = "ReadGate 过闸 (receipts scope=mine 项目并集裁行); project/customer/receivable/"
                    + "from/to/month 筛选; 按实际到账日倒序, 含到账月份/批次与操作时间")
    public ApiResult<ReceiptsReadResult> receipts(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String receivable,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String month) {
        return ApiResult.ok(gate.page(ArConstants.KEY_RECEIPTS,
                receiptQueryService.rows(project, customer, receivable, from, to, month),
                roles.current(), ReceiptsReadResult::new));
    }
}
