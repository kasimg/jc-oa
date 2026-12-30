package com.jc.oa.ar.dto;

import java.util.List;

/**
 * 销项发票原始凭证及识别结果: 原件 + OCR 原值 + 人工确认值 + 提交前差异。
 */
public record ArInvoiceSourceView(List<ArInvoiceAttachmentView> attachments, Object ocrRaw,
        Object confirmed, Object diff) {
}
