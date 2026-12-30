package com.jc.oa.ar.dto;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;

/**
 * 发票读侧批量装载的关联/来源/应收附加面 (一次查禁 N+1; 供发票行组装与后续台账复用)。
 * 私有 Map 封装为业务访问方法, 避免服务层向外暴露 Map 出参。
 */
public final class ArInvoiceExtrasView {

    /** 开票生成的应收单投影 (单号/状态/实际到账日/金额) */
    public record Receipt(String id, Integer status, LocalDate receivedOn, BigDecimal amount) {
    }

    private final Map<Long, List<ArInvoiceLinkView>> links;
    private final Map<Long, String> linkedAmounts;
    private final Map<Long, ArInvoiceSourceView> sources;
    private final Map<Long, Receipt> receivables;

    public ArInvoiceExtrasView(Map<Long, List<ArInvoiceLinkView>> links,
            Map<Long, String> linkedAmounts, Map<Long, ArInvoiceSourceView> sources,
            Map<Long, Receipt> receivables) {
        this.links = links;
        this.linkedAmounts = linkedAmounts;
        this.sources = sources;
        this.receivables = receivables;
    }

    public static ArInvoiceExtrasView empty() {
        return new ArInvoiceExtrasView(Map.of(), Map.of(), Map.of(), Map.of());
    }

    public List<ArInvoiceLinkView> linksOf(Long invoiceId) {
        return invoiceId == null ? List.of() : links.getOrDefault(invoiceId, List.of());
    }

    public String linkedAmountOf(Long invoiceId) {
        return invoiceId == null ? "0.00" : linkedAmounts.getOrDefault(invoiceId, "0.00");
    }

    public ArInvoiceSourceView sourceOf(Long invoiceId) {
        return invoiceId == null ? null : sources.get(invoiceId);
    }

    public Receipt receiptOf(Long invoiceId) {
        return invoiceId == null ? null : receivables.get(invoiceId);
    }
}
