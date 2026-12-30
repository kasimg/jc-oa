package com.jc.oa.ar.dto;

/**
 * 发票原件附件入参 (经 /file/upload 落 ar 域后随开票登记提交; path 为相对路径)。
 */
public record ArInvoiceAttachmentRequest(String name, Long size, String type, String path) {
}
