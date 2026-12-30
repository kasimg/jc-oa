package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.ar.ArConstants;
import com.jc.oa.ar.mapping.ArMapping;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.enums.TrailDocTypeEnum;
import com.jc.oa.common.trail.service.BizTrailQueryService;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.InvoiceItem;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.InvoicesView;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.LinkItem;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.ReceiptItem;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.ReceivableItem;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.ReceivablesView;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceLinkRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.ReceivableRef;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 对账台账下钻-客户侧装配 (ticket 08): 销项发票/开票主体/关联结算期/应收单/到账记录。
 * 仅金额角色可见时由 detail 服务调用 (非金额角色整节不出); 金额与计算沿用已核对票面与实收记录。
 */
@Component
@RequiredArgsConstructor
public class SettleReconcileInvoiceAssembler {

    private final BizTrailQueryService trailQuery;

    public InvoicesView invoices(SettleReconcileSource.Snapshot snap, Long projectId, String month) {
        List<InvoiceRef> invoices = new ArrayList<>();
        for (InvoiceRef inv : snap.invoices) {
            if (projectId.equals(inv.projectId())
                    && month.equals(SettlePayableSupport.monthOf(inv.issuedOn()))) {
                invoices.add(inv);
            }
        }
        invoices.sort(Comparator.comparing(InvoiceRef::id));
        Map<Long, TimelineRowView.SourceView> sources = sourcesOf(invoices);
        Map<Long, SettleCustomerEntity> headerById = customerHeaderById(snap);
        Map<Long, ReceivableRef> arByInvoice = new LinkedHashMap<>();
        for (ReceivableRef r : snap.receivables) {
            if (r.invoiceId() != null) {
                arByInvoice.putIfAbsent(r.invoiceId(), r);
            }
        }
        BigDecimal total = BigDecimal.ZERO;
        Set<String> entities = new LinkedHashSet<>();
        List<InvoiceItem> items = new ArrayList<>();
        for (InvoiceRef inv : invoices) {
            List<InvoiceLinkRef> links = snap.linksByInvoice.getOrDefault(inv.id(), List.of());
            BigDecimal linked = linkTotal(links);
            total = total.add(OaTexts.nvl(inv.amountIncl()));
            if (OaTexts.hasText(inv.sellerName())) {
                entities.add(inv.sellerName());
            }
            items.add(invoiceItem(inv, links, linked, headerById, arByInvoice.get(inv.id()),
                    sources.get(inv.id())));
        }
        return new InvoicesView(items.size(), SettleMapping.moneyOut(total),
                String.valueOf(entities.size()), items);
    }

    public ReceivablesView receivables(SettleReconcileSource.Snapshot snap, LedgerProjectRef project,
            String month, Set<Long> invoiceIds) {
        Set<Long> ids = receivableIds(snap, project.pid(), month, invoiceIds);
        List<ReceivableItem> items = new ArrayList<>();
        for (ReceivableRef r : snap.receivables) {
            if (ids.contains(r.id())) {
                items.add(receivableItem(r, project));
            }
        }
        items.sort(Comparator.comparing(ReceivableItem::id));
        List<ReceiptItem> receipts = new ArrayList<>();
        List<ReceiptItem> unattributed = new ArrayList<>();
        for (SettleReconcileSource.ReceiptFact fact : snap.receiptFacts) {
            if (!project.pid().equals(fact.projectId())) {
                continue;
            }
            if (month.equals(SettlePayableSupport.monthOf(fact.receivedOn()))
                    || ids.contains(fact.receivableId())) {
                receipts.add(receiptItem(fact));
            }
        }
        for (SettleReconcileSource.ReceiptFact fact : snap.unattributedReceipts) {
            if (project.pid().equals(fact.projectId())) {
                unattributed.add(receiptItem(fact));
            }
        }
        receipts.sort(Comparator.comparing(ReceiptItem::receivedOn).thenComparing(ReceiptItem::id));
        unattributed.sort(Comparator.comparing(ReceiptItem::id));
        return new ReceivablesView(items, receipts, unattributed);
    }

    private Set<Long> receivableIds(SettleReconcileSource.Snapshot snap, Long projectId, String month,
            Set<Long> invoiceIds) {
        Set<Long> ids = new LinkedHashSet<>(invoiceIds);
        for (ReceivableRef r : snap.receivables) {
            if (!projectId.equals(r.projectId())) {
                continue;
            }
            boolean receivedMonth = r.receivedOn() != null
                    && month.equals(SettlePayableSupport.monthOf(r.receivedOn()));
            if (receivedMonth || r.invoiceId() != null && invoiceIds.contains(r.invoiceId())) {
                ids.add(r.id());
            }
        }
        for (SettleReconcileSource.ReceiptFact fact : snap.receiptFacts) {
            if (projectId.equals(fact.projectId())
                    && month.equals(SettlePayableSupport.monthOf(fact.receivedOn()))) {
                ids.add(fact.receivableId());
            }
        }
        return ids;
    }

    private Map<Long, TimelineRowView.SourceView> sourcesOf(List<InvoiceRef> invoices) {
        Map<Long, TimelineRowView.SourceView> out = new LinkedHashMap<>();
        List<Long> ids = invoices.stream().map(InvoiceRef::id).toList();
        if (ids.isEmpty()) {
            return out;
        }
        for (BizTrailQueryService.LatestSource row : trailQuery.latestSources(
                TrailDocTypeEnum.SALES_INVOICE.code(), ids)) {
            out.put(row.docId(), row.source());
        }
        return out;
    }

    private static Map<Long, SettleCustomerEntity> customerHeaderById(SettleReconcileSource.Snapshot snap) {
        Map<Long, SettleCustomerEntity> out = new LinkedHashMap<>();
        for (SettleCustomerEntity head : snap.customerHeaders) {
            out.put(head.getId(), head);
        }
        return out;
    }

    private static BigDecimal linkTotal(List<InvoiceLinkRef> links) {
        BigDecimal total = BigDecimal.ZERO;
        for (InvoiceLinkRef link : links) {
            total = total.add(OaTexts.nvl(link.linkAmount()));
        }
        return total;
    }

    private InvoiceItem invoiceItem(InvoiceRef inv, List<InvoiceLinkRef> links, BigDecimal linked,
            Map<Long, SettleCustomerEntity> headerById, ReceivableRef ar,
            TimelineRowView.SourceView source) {
        List<LinkItem> linkItems = new ArrayList<>();
        for (InvoiceLinkRef link : links) {
            linkItems.add(linkItem(link, headerById.get(link.settleId())));
        }
        BigDecimal excl = amountExcl(inv);
        BigDecimal tax = amountTax(inv, excl);
        return new InvoiceItem(String.valueOf(inv.id()), OaTexts.text(inv.invoiceNo()),
                OaTexts.text(inv.invoiceType()), SettleMapping.date(inv.issuedOn()),
                SettleMapping.moneyOut(inv.amountIncl()), SettleMapping.moneyOut(excl),
                SettleMapping.moneyOut(tax), ArMapping.taxText(inv.taxRate()),
                ArMapping.payText(inv.payState()), OaTexts.text(inv.sellerName()),
                OaTexts.text(inv.sellerTaxId()), OaTexts.text(inv.buyerName()),
                OaTexts.text(inv.buyerTaxId()),
                links.isEmpty() ? ArConstants.LINK_STATUS_PENDING : ArConstants.LINK_STATUS_LINKED,
                SettleMapping.moneyOut(linked), inv.version() == null ? 1 : inv.version(), linkItems,
                arId(ar), arCode(ar), arState(ar), arAmount(ar), arReceived(ar), source);
    }

    private static LinkItem linkItem(InvoiceLinkRef link, SettleCustomerEntity head) {
        return new LinkItem(OaTexts.text(link.settleId()), headPeriod(head), headStart(head),
                headEnd(head), SettleMapping.moneyOut(link.linkAmount()), headTotal(head));
    }

    private static String headPeriod(SettleCustomerEntity h) {
        return h == null ? EMPTY : OaTexts.text(h.getPeriod());
    }

    private static String headStart(SettleCustomerEntity h) {
        return h == null ? EMPTY : SettleMapping.date(h.getStartOn());
    }

    private static String headEnd(SettleCustomerEntity h) {
        return h == null ? EMPTY : SettleMapping.date(h.getEndOn());
    }

    private static String headTotal(SettleCustomerEntity h) {
        return h == null ? EMPTY : SettleMapping.moneyOut(h.getAmountTotal());
    }

    private static String arId(ReceivableRef ar) {
        return ar == null ? EMPTY : String.valueOf(ar.id());
    }

    private static String arCode(ReceivableRef ar) {
        return ar == null ? EMPTY : OaTexts.text(ar.code());
    }

    private static String arState(ReceivableRef ar) {
        return ar == null ? EMPTY : ArMapping.stateText(ar.status());
    }

    private static String arAmount(ReceivableRef ar) {
        return ar == null ? EMPTY : SettleMapping.moneyOut(ar.amount());
    }

    private static String arReceived(ReceivableRef ar) {
        return ar == null ? EMPTY : SettleMapping.date(ar.receivedOn());
    }

    private static BigDecimal amountExcl(InvoiceRef inv) {
        return inv.amountExcl() != null ? OaMoneyUtils.cents(inv.amountExcl())
                : ArMapping.derivedExcl(inv.amountIncl(), inv.taxRate());
    }

    private static BigDecimal amountTax(InvoiceRef inv, BigDecimal excl) {
        return inv.taxAmount() != null ? OaMoneyUtils.cents(inv.taxAmount())
                : OaMoneyUtils.cents(OaTexts.nvl(inv.amountIncl()).subtract(excl));
    }

    private static ReceivableItem receivableItem(ReceivableRef r, LedgerProjectRef project) {
        return new ReceivableItem(String.valueOf(r.id()), OaTexts.text(r.code()),
                r.customerId() == null ? EMPTY : String.valueOf(r.customerId()),
                OaTexts.text(project.customerShort()), OaTexts.text(r.invoiceNo()),
                SettleMapping.moneyOut(r.amount()), ArMapping.stateText(r.status()),
                SettleMapping.date(r.dueOn()), SettleMapping.date(r.receivedOn()),
                OaTexts.text(r.remark()));
    }

    private static ReceiptItem receiptItem(SettleReconcileSource.ReceiptFact fact) {
        String id = fact.id() == null ? "legacy-" + fact.receivableId() : String.valueOf(fact.id());
        return new ReceiptItem(id, OaTexts.text(fact.receivableCode()), OaTexts.text(fact.receivableCode()),
                SettleMapping.moneyOut(fact.amount()), SettleMapping.date(fact.receivedOn()),
                SettlePayableSupport.monthOf(fact.receivedOn()),
                fact.batchId() == null ? EMPTY : String.valueOf(fact.batchId()),
                OaTexts.text(fact.source()), OaTexts.text(fact.operatorName()),
                SettleMapping.minute(fact.createdAt()), fact.legacy(), fact.verifyStatus());
    }
}
