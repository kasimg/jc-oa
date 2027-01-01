package com.jc.oa.pricinghistory.controller;

import com.jc.oa.common.file.DownloadSupport;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.pricinghistory.PricingHistoryConstants;
import com.jc.oa.pricinghistory.dto.PricingHistoryExportRequest;
import com.jc.oa.pricinghistory.dto.PricingHistoryQuery;
import com.jc.oa.pricinghistory.dto.PricingHistoryReadResult;
import com.jc.oa.pricinghistory.service.PricingHistoryExportService;
import com.jc.oa.pricinghistory.service.PricingHistoryQueryService;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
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
 * 历史计价台账读端点与导出 (ticket 06):
 * GET /api/pricingHistory 读键 pricingHistory 经 ReadGate pageByProjectTabs 过闸
 * (持 act:pricingHistory.all 或 act:project.tab.all 全量，否则按项目页签权限点裁行);
 * POST /api/pricingHistory/export 写点 pricingHistory.export 与列表同筛选/范围/字段脱敏直出 xlsx.
 */
@Tag(name = "历史计价台账", description = "客户侧与执行侧报价、参考价、结算与调价追溯 (读/导出)")
@RestController
@RequestMapping("/api")
@RequiredArgsConstructor
public class PricingHistoryController {

    private static final String POINT_PRICING_HISTORY_ALL = "act:pricingHistory.all";

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final PointGate pointGate;
    private final PricingHistoryQueryService queryService;
    private final PricingHistoryExportService exportService;

    @GetMapping("/pricingHistory")
    @Operation(summary = "历史计价台账行集",
            description = "支持 project/customer/supplier/from/to/dataType/unit/condition/side/entryKind/id/customerPricingId 过滤; "
                    + "ReadGate pageByProjectTabs (denyBases supplier; 持 act:pricingHistory.all 或 act:project.tab.all 全量); "
                    + "项目经理仅见执行侧记录, 客户侧单价/金额/客户全称按字段权限隐藏")
    public ApiResult<PricingHistoryReadResult> pricingHistory(
            @RequestParam(required = false) String project,
            @RequestParam(required = false) String customer,
            @RequestParam(required = false) String supplier,
            @RequestParam(required = false) String from,
            @RequestParam(required = false) String to,
            @RequestParam(required = false) String dataType,
            @RequestParam(required = false) String unit,
            @RequestParam(required = false) String condition,
            @RequestParam(required = false) String side,
            @RequestParam(required = false) String entryKind,
            @RequestParam(required = false) String id,
            @RequestParam(required = false) String customerPricingId,
            @RequestParam(required = false) String base,
            @RequestParam(required = false) String executionDetailId) {
        RoleView role = roles.current();
        PricingHistoryQuery query = new PricingHistoryQuery(project, customer, supplier, from, to,
                dataType, unit, condition, side, entryKind, id, customerPricingId, base,
                executionDetailId);
        List<com.jc.oa.pricinghistory.dto.PricingHistoryView> rows =
                role != null && PricingHistoryConstants.DENY_BASES.contains(role.base())
                        ? null : queryService.list(query, role);
        return ApiResult.ok(gate.pageByProjectTabs(PricingHistoryConstants.READ_KEY, rows, role,
                pointGate, PricingHistoryReadResult::new, POINT_PRICING_HISTORY_ALL));
    }

    @RequiresPoint(PricingHistoryConstants.EXPORT_POINT)
    @PostMapping("/pricingHistory/export")
    @Operation(summary = "导出历史计价台账当前筛选结果 xlsx",
            description = "写点 pricingHistory.export; 与列表同筛选/同读闸范围/同字段脱敏; "
                    + "hiddenColumns 隐藏列不入表头与行; 二进制直出不走 envelope")
    public ResponseEntity<Resource> pricingHistoryExport(@RequestBody PricingHistoryExportRequest req) {
        PricingHistoryExportService.ExportFile file = exportService.export(req);
        return DownloadSupport.attachment(file.bytes(), file.fileName(),
                MediaType.APPLICATION_OCTET_STREAM);
    }
}
