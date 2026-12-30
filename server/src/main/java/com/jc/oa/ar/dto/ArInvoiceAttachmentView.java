package com.jc.oa.ar.dto;

/** 发票原件附件元数据 (与统一业务时间线附件同形)。 */
public record ArInvoiceAttachmentView(String id, String name, Long size, String type, String path) {
}
