package com.jc.oa.baseoperating.controller;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.service.BaseOperatingPayrollBatchWriteService;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.hros.payroll.dto.BasePayrollBatchIdRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollConfirmPayRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollPayBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.BasePayrollSlipBatchCreateRequest;
import com.jc.oa.hros.payroll.dto.PayrollPayBatchExportView;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 基地经营-电子工资条批与工资发放批写端点 (ticket 09):
 * - 工资条批与发放批创建/删除挂 baseoperating.payroll;
 * - 打款清单 CSV 导出挂 baseoperating.payroll / baseoperating.payconfirm;
 * - 出纳确认实际发放仅挂 baseoperating.payconfirm (核算无此点禁止确认发放)。
 */
@Tag(name = "基地经营-基地薪酬批次写", description = "电子工资条批 / 工资发放批建删 / CSV 导出 / 出纳确认发放")
@RestController
@RequestMapping("/api/base-operating/payroll")
@RequiredArgsConstructor
public class BaseOperatingPayrollBatchWriteController {

    private final BaseOperatingPayrollBatchWriteService writeService;

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/slip-batch/create")
    @Operation(summary = "创建基地电子工资条批（灵活选人+版本防重）")
    public ApiResult<Long> createSlipBatch(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollSlipBatchCreateRequest req) {
        return ApiResult.ok(writeService.createSlipBatch(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/slip-batch/send")
    @Operation(summary = "发送基地电子工资条批")
    public ApiResult<Integer> sendSlipBatch(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollBatchIdRequest req) {
        return ApiResult.ok(writeService.sendSlipBatch(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/slip-batch/delete")
    @Operation(summary = "删除未发送的基地电子工资条批")
    public ApiResult<Void> deleteSlipBatch(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollBatchIdRequest req) {
        writeService.deleteSlipBatch(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/slip-feedback/handle")
    @Operation(summary = "标记基地工资条异议已处理")
    public ApiResult<Void> handleSlipFeedback(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollBatchIdRequest req) {
        writeService.handleSlipFeedback(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/pay-batch/create")
    @Operation(summary = "创建基地工资发放批（灵活选人+同月硬限1次+固化实发与银行卡快照）")
    public ApiResult<Long> createPayBatch(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollPayBatchCreateRequest req) {
        return ApiResult.ok(writeService.createPayBatch(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYROLL)
    @PostMapping("/pay-batch/delete")
    @Operation(summary = "删除未确认发放的基地工资发放批（释放人员）")
    public ApiResult<Void> deletePayBatch(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollBatchIdRequest req) {
        writeService.deletePayBatch(baseId, req);
        return ApiResult.ok(null);
    }

    @RequiresPoint({BaseOperatingConstants.POINT_PAYROLL, BaseOperatingConstants.POINT_PAYCONFIRM})
    @PostMapping("/pay-batch/export-bank")
    @Operation(summary = "导出基地工资发放打款清单 CSV")
    public ApiResult<PayrollPayBatchExportView> exportPayBatchBankCsv(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollBatchIdRequest req) {
        return ApiResult.ok(writeService.exportPayBatchBankCsv(baseId, req));
    }

    @RequiresPoint(BaseOperatingConstants.POINT_PAYCONFIRM)
    @PostMapping("/pay-batch/confirm-pay")
    @Operation(summary = "出纳确认实际发放（登记实发日期并永久锁定批次）")
    public ApiResult<Void> confirmPay(
            @RequestParam(required = false) Long baseId,
            @Valid @RequestBody BasePayrollConfirmPayRequest req) {
        writeService.confirmPay(baseId, req);
        return ApiResult.ok(null);
    }
}
