package com.jc.oa.ar.controller;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.dto.ArConfirmPayBatchRequest;
import com.jc.oa.ar.dto.ArConfirmPayRequest;
import com.jc.oa.ar.dto.ArCustMapView;
import com.jc.oa.ar.dto.ArInvoiceLaunchView;
import com.jc.oa.ar.dto.ArInvoiceLinkRequest;
import com.jc.oa.ar.dto.ArInvoiceUnlinkRequest;
import com.jc.oa.ar.dto.ArInvoiceUpdateRequest;
import com.jc.oa.ar.dto.ArInvoiceView;
import com.jc.oa.ar.dto.ArReceiptBatchView;
import com.jc.oa.ar.dto.ArCustMapSaveRequest;
import com.jc.oa.ar.dto.ArDunningRequest;
import com.jc.oa.ar.dto.ArFinishEntryRequest;
import com.jc.oa.ar.dto.ArInvoiceLaunchRequest;
import com.jc.oa.ar.dto.ArManualEntryRequest;
import com.jc.oa.ar.dto.ArReceivableView;
import com.jc.oa.ar.dto.ArUploadSettleRequest;
import com.jc.oa.ar.service.ArCustMapService;
import com.jc.oa.ar.service.ArFlowService;
import com.jc.oa.ar.service.ArInvoiceCorrectionWriteService;
import com.jc.oa.ar.service.ArInvoiceLinkWriteService;
import com.jc.oa.ar.service.ArInvoiceService;
import com.jc.oa.ar.service.ArReceiptWriteService;
import com.jc.oa.common.file.FileConstants;
import com.jc.oa.common.web.ApiResult;
import com.jc.oa.ocr.dto.OcrExtractRequest;
import com.jc.oa.ocr.dto.OcrExtractView;
import com.jc.oa.ocr.service.OcrExtractService;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import com.jc.oa.common.permission.annotation.RequiresPoint;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * AR 域写端点 (契约 §2) —— 动作式 POST /api/ar/&lt;action&gt;, 动作名照契约
 * (manual-entry/invoice-launch/confirm-pay/dunning/finish-entry/upload-settle/
 * custmap-add/custmap-update/invoice-ocr; 前 8 动作照契约表格实现, invoice-ocr 为 2026-12-22
 * 收款管理发票 OCR 刀新增的销项票识别建议值口, 不写库)。
 * HTTP 恒 200, 业务失败走 envelope code (AR-0001~0005); data = 重读后的该行/该键
 * 聚合 (invoice-launch 例外: {inv, ar} 两行)。操作人一律会话昵称 (A4), 请求体不含 who。
 *
 * <p>返回行端点脱敏走 4.2 新链: {@link com.jc.oa.ar.dto.ArReceivableView} /
 * {@link com.jc.oa.ar.dto.ArInvoiceView} 挂 @JsonFilter+@Masked(HIDE), 判定源 fieldAcl
 * (amount/tax) 与老链 echo 删键同效。custMap 无标注不接 (将来加标注须连带补)。</p>
 */
@Tag(name = "收款与开票", description = "手动录入/开票/确认收款/催收/录入完成/结算单上传/映射维护/发票识别")
@RestController
@RequestMapping("/api/ar")
@RequiredArgsConstructor
public class ArController {

    private final ArFlowService flowService;
    private final ArReceiptWriteService receiptService;
    private final ArInvoiceService invoiceService;
    private final ArInvoiceCorrectionWriteService correctionService;
    private final ArInvoiceLinkWriteService linkService;
    private final ArCustMapService custMapService;
    private final OcrExtractService ocrExtractService;

    @RequiresPoint(ArConstants.ENTRY)
    @PostMapping("/manual-entry")
    public ApiResult<ArReceivableView> manualEntry(@RequestBody ArManualEntryRequest req) {
        return ApiResult.ok(flowService.manualEntry(req));
    }

    @RequiresPoint(ArConstants.INVOICE_POINT)
    @PostMapping("/invoice-launch")
    public ApiResult<ArInvoiceLaunchView> invoiceLaunch(@RequestBody ArInvoiceLaunchRequest req) {
        // {inv, ar} 两行混装: 脱敏收窄由两 DTO 的 @JsonFilter 序列化期按各自读键 fieldAcl 判定
        return ApiResult.ok(invoiceService.launch(req));
    }

    @RequiresPoint(ArConstants.INVOICE_POINT)
    @PostMapping("/invoice-update")
    public ApiResult<ArInvoiceView> invoiceUpdate(@RequestBody ArInvoiceUpdateRequest req) {
        return ApiResult.ok(correctionService.update(req));
    }

    @RequiresPoint(ArConstants.INVOICE_POINT)
    @PostMapping("/invoice-link")
    public ApiResult<ArInvoiceView> invoiceLink(@RequestBody ArInvoiceLinkRequest req) {
        return ApiResult.ok(linkService.link(req));
    }

    @RequiresPoint(ArConstants.INVOICE_POINT)
    @PostMapping("/invoice-unlink")
    public ApiResult<ArInvoiceView> invoiceUnlink(@RequestBody ArInvoiceUnlinkRequest req) {
        return ApiResult.ok(linkService.unlink(req));
    }

    @RequiresPoint({ArConstants.INVOICE_POINT, ArConstants.ENTRY})
    @PostMapping("/invoice-ocr")
    public ApiResult<OcrExtractView> invoiceOcr(@Valid @RequestBody OcrExtractRequest req) {
        // 只出建议值不落库: 识别图必须是 ar 域图片 (关联域闸在编排内), 前端核对后走 /invoice-launch 写链
        return ApiResult.ok(ocrExtractService.extract(req, FileConstants.BIZ_AR));
    }

    @RequiresPoint(ArConstants.RECEIPT_POINT)
    @PostMapping("/confirm-pay")
    public ApiResult<ArReceivableView> confirmPay(@RequestBody ArConfirmPayRequest req) {
        return ApiResult.ok(receiptService.confirmPay(req));
    }

    @RequiresPoint(ArConstants.RECEIPT_POINT)
    @PostMapping("/confirm-pay-batch")
    public ApiResult<ArReceiptBatchView> confirmPayBatch(@RequestBody ArConfirmPayBatchRequest req) {
        return ApiResult.ok(receiptService.confirmPayBatch(req));
    }

    @RequiresPoint(ArConstants.DUNNING_POINT)
    @PostMapping("/dunning")
    public ApiResult<ArReceivableView> dunning(@RequestBody ArDunningRequest req) {
        return ApiResult.ok(flowService.dunning(req));
    }

    @RequiresPoint(ArConstants.ENTRY)
    @PostMapping("/finish-entry")
    public ApiResult<ArReceivableView> finishEntry(@RequestBody ArFinishEntryRequest req) {
        return ApiResult.ok(flowService.finishEntry(req));
    }

    @RequiresPoint(ArConstants.ENTRY)
    @PostMapping("/upload-settle")
    public ApiResult<ArReceivableView> uploadSettle(@RequestBody ArUploadSettleRequest req) {
        return ApiResult.ok(flowService.uploadSettle(req));
    }

    @RequiresPoint(ArConstants.ENTRY)
    @PostMapping("/custmap-add")
    public ApiResult<ArCustMapView> custmapAdd(@RequestBody ArCustMapSaveRequest req) {
        return ApiResult.ok(custMapService.add(req));
    }

    @RequiresPoint(ArConstants.ENTRY)
    @PostMapping("/custmap-update")
    public ApiResult<ArCustMapView> custmapUpdate(@RequestBody ArCustMapSaveRequest req) {
        return ApiResult.ok(custMapService.update(req));
    }
}
