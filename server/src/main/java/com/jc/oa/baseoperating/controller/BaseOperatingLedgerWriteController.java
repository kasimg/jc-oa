package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentCreateRequest;
import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentView;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerExportRequest;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerExportView;
import com.jc.oa.baseoperating.service.BaseOperatingAdjustmentWriteService;
import com.jc.oa.baseoperating.service.BaseOperatingLedgerQueryService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营微调追加与经营台账导出写端点。
 */
@Tag(name = "基地经营-台账与微调写", description = "追加经营微调 / 导出经营台账 CSV")
@RestController
@RequestMapping("/api/base-operating")
@RequiredArgsConstructor
public class BaseOperatingLedgerWriteController {

    private final BaseOperatingAdjustmentWriteService adjustmentWriteService;
    private final BaseOperatingLedgerQueryService ledgerQueryService;

    @PostMapping("/adjustment/create")
    @RequiresPoint(BaseOperatingConstants.POINT_EXPENSE)
    @Operation(summary = "追加基地经营微调", description = "append-only 记录正负微调与必填原因，绝不修改审批原单或实付流水")
    public ApiResult<BaseOperatingAdjustmentView> createAdjustment(
            @Valid @RequestBody BaseOperatingAdjustmentCreateRequest req) {
        return ApiResult.ok(adjustmentWriteService.create(req));
    }

    @PostMapping("/ledger/export")
    @RequiresPoint(BaseOperatingConstants.POINT_VIEW)
    @Operation(summary = "导出基地经营台账 CSV", description = "按当前筛选口径导出原始台账（严禁含逐人工资）")
    public ApiResult<BaseOperatingLedgerExportView> exportLedger(
            @RequestBody(required = false) BaseOperatingLedgerExportRequest req) {
        return ApiResult.ok(ledgerQueryService.exportCsv(req));
    }
}
