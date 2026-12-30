package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseOperatingAdjustmentsResult;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerResult;
import com.jc.oa.baseoperating.service.BaseOperatingAdjustmentQueryService;
import com.jc.oa.baseoperating.service.BaseOperatingAdjustmentQueryService.AdjustmentListResult;
import com.jc.oa.baseoperating.service.BaseOperatingLedgerQueryService;
import com.jc.oa.baseoperating.service.BaseOperatingLedgerQueryService.LedgerQueryResult;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.web.ApiResult;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营微调层与经营台账读端点（全部经 ReadGate 过闸，严格隔离基地范围与逐人工资）。
 */
@Tag(name = "基地经营-台账与微调读", description = "基地经营微调记录查询 / 经营台账聚合筛选与来源追溯")
@RestController
@RequestMapping("/api/base-operating")
@RequiredArgsConstructor
public class BaseOperatingLedgerReadController {

    private final ReadGate gate;
    private final RoleViewSource roles;
    private final BaseOperatingAdjustmentQueryService adjustmentQueryService;
    private final BaseOperatingLedgerQueryService ledgerQueryService;

    @GetMapping("/adjustment/list")
    @Operation(summary = "基地经营微调列表", description = "按基地、归属月与支出分类查询 append-only 经营微调记录")
    public ApiResult<BaseOperatingAdjustmentsResult> adjustmentList(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String kw) {
        AdjustmentListResult result = adjustmentQueryService.list(baseId, month, categoryId, kw);
        List<Object> rows = List.copyOf(result.rows());
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_ADJUSTMENTS, rows, roles.current(),
                (r, h) -> new BaseOperatingAdjustmentsResult(
                        r, h, r == null ? null : result.adjustmentTotal())));
    }

    @GetMapping("/ledger")
    @Operation(summary = "基地经营原始台账", description = "分列呈现内部结算、薪酬封账与发放批汇总、需付款支出、净实付、仅备案与经营微调")
    public ApiResult<BaseOperatingLedgerResult> ledger(
            @RequestParam(required = false) Long baseId,
            @RequestParam(required = false) String month,
            @RequestParam(required = false) Long categoryId,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) Boolean hasDiff,
            @RequestParam(required = false) String recordType,
            @RequestParam(required = false) String kw) {
        LedgerQueryResult result = ledgerQueryService.ledger(
                baseId, month, categoryId, status, hasDiff, recordType, kw);
        List<Object> rows = List.copyOf(result.rows());
        return ApiResult.ok(gate.page(BaseOperatingConstants.READ_KEY_LEDGER, rows, roles.current(),
                (r, h) -> new BaseOperatingLedgerResult(
                        r, h, r == null ? null : result.summary())));
    }
}
