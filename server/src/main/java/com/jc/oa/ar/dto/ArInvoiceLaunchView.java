package com.jc.oa.ar.dto;

/** invoice-launch 出参 ({inv, ar} 两行, 前端分别重注 INVOICES/RECEIVABLES)。 */
public record ArInvoiceLaunchView(ArInvoiceView inv, ArReceivableView ar) {
}
