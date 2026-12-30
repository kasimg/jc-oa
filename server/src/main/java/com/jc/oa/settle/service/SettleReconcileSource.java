package com.jc.oa.settle.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleCustomerMapper;
import com.jc.oa.settle.mapper.SettleInternalCostRefMapper;
import com.jc.oa.settle.mapper.SettleInternalCostRefMapper.InternalSettleRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceLinkRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.ReceiptRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.ReceivableRef;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目月度对账台账读模型装载件 (ticket 08): 一次装载结算域快照 (复用 ticket 06 SettlePayableSource)
 * + 客户结算期 + 销项发票/应收/回款投影, 口径计算全在内存按业务月份归集 (禁 N+1)。
 */
@Component
@RequiredArgsConstructor
@Transactional(readOnly = true)
class SettleReconcileSource {

    private final SettlePayableSource payableSource;
    private final SettleReconcileRefMapper refMapper;
    private final SettleCustomerMapper customerMapper;
    private final SettleInternalCostRefMapper internalCostRefMapper;
    private final ProjectNoQuery projectNoQuery;

    /** 统一回款事实 (new receipt 行或存量 status=2 已回款应收补入; legacy 标待核实) */
    record ReceiptFact(Long id, Long receivableId, String receivableCode, Long customerId,
            Long projectId, BigDecimal amount, LocalDate receivedOn, Long batchId, String source,
            String operatorName, LocalDateTime createdAt, boolean legacy, String verifyStatus) {
    }

    static final class Snapshot {
        final SettlePayableSource.Snapshot payable;
        final List<LedgerProjectRef> projects;
        final Map<Long, LedgerProjectRef> projectById;
        final Map<String, LedgerProjectRef> projectByCode;
        final List<SettleCustomerEntity> customerHeaders;
        final List<InvoiceRef> invoices;
        final Map<Long, List<InvoiceLinkRef>> linksByInvoice;
        final Map<Long, List<InvoiceLinkRef>> linksBySettle;
        final List<ReceivableRef> receivables;
        final Map<Long, ReceivableRef> receivableById;
        final Map<Long, List<ReceiptRef>> receiptsByReceivable;
        final List<ReceiptFact> receiptFacts;
        final List<ReceiptFact> unattributedReceipts;
        final Map<Long, String> supplierCodes;
        final List<InternalSettleRef> internalSettlements;

        Snapshot(SettlePayableSource.Snapshot payable, List<LedgerProjectRef> projects,
                Map<Long, LedgerProjectRef> projectById, Map<String, LedgerProjectRef> projectByCode,
                List<SettleCustomerEntity> customerHeaders, List<InvoiceRef> invoices,
                Map<Long, List<InvoiceLinkRef>> linksByInvoice,
                Map<Long, List<InvoiceLinkRef>> linksBySettle, List<ReceivableRef> receivables,
                Map<Long, ReceivableRef> receivableById,
                Map<Long, List<ReceiptRef>> receiptsByReceivable, List<ReceiptFact> receiptFacts,
                List<ReceiptFact> unattributedReceipts, Map<Long, String> supplierCodes,
                List<InternalSettleRef> internalSettlements) {
            this.payable = payable;
            this.projects = projects;
            this.projectById = projectById;
            this.projectByCode = projectByCode;
            this.customerHeaders = customerHeaders;
            this.invoices = invoices;
            this.linksByInvoice = linksByInvoice;
            this.linksBySettle = linksBySettle;
            this.receivables = receivables;
            this.receivableById = receivableById;
            this.receiptsByReceivable = receiptsByReceivable;
            this.receiptFacts = receiptFacts;
            this.unattributedReceipts = unattributedReceipts;
            this.supplierCodes = supplierCodes;
            this.internalSettlements = internalSettlements;
        }
    }

    Snapshot load() {
        SettlePayableSource.Snapshot payable = payableSource.load();
        List<LedgerProjectRef> projects = refMapper.ledgerProjects();
        Map<Long, LedgerProjectRef> projectById = new LinkedHashMap<>();
        Map<String, LedgerProjectRef> projectByCode = new LinkedHashMap<>();
        indexProjects(projects, projectById, projectByCode);
        List<SettleCustomerEntity> headers = headers();
        List<InvoiceRef> invoices = refMapper.ledgerInvoices();
        Map<Long, List<InvoiceLinkRef>> linksByInvoice = new LinkedHashMap<>();
        Map<Long, List<InvoiceLinkRef>> linksBySettle = new LinkedHashMap<>();
        indexLinks(refMapper.ledgerInvoiceLinks(), linksByInvoice, linksBySettle);
        List<ReceivableRef> receivables = refMapper.ledgerReceivables();
        Map<Long, ReceivableRef> receivableById = new LinkedHashMap<>();
        for (ReceivableRef r : receivables) {
            receivableById.put(r.id(), r);
        }
        List<ReceiptRef> receipts = refMapper.ledgerReceipts();
        Map<Long, List<ReceiptRef>> receiptsByReceivable = new LinkedHashMap<>();
        indexReceipts(receipts, receiptsByReceivable);
        List<ReceiptFact> facts = receiptFacts(receipts, receivableById);
        List<ReceiptFact> unattributed = new ArrayList<>();
        addLegacyReceipts(receivables, receiptsByReceivable, facts, unattributed);
        Map<Long, String> supplierCodes = supplierCodes(payable);
        List<InternalSettleRef> internalSettlements = internalCostRefMapper.activeSettlements();
        return new Snapshot(payable, projects, projectById, projectByCode, headers, invoices,
                linksByInvoice, linksBySettle, receivables, receivableById, receiptsByReceivable,
                facts, unattributed, supplierCodes, internalSettlements);
    }

    private List<SettleCustomerEntity> headers() {
        return customerMapper.selectList(Wrappers.<SettleCustomerEntity>lambdaQuery()
                .orderByAsc(SettleCustomerEntity::getProjectId)
                .orderByAsc(SettleCustomerEntity::getPeriod)
                .orderByAsc(SettleCustomerEntity::getId));
    }

    private static void indexProjects(List<LedgerProjectRef> projects,
            Map<Long, LedgerProjectRef> byId, Map<String, LedgerProjectRef> byCode) {
        for (LedgerProjectRef p : projects) {
            if (p.pid() != null) {
                byId.put(p.pid(), p);
            }
            if (p.pcode() != null && !p.pcode().isEmpty()) {
                byCode.putIfAbsent(p.pcode(), p);
            }
        }
    }

    private static void indexLinks(List<InvoiceLinkRef> links,
            Map<Long, List<InvoiceLinkRef>> byInvoice, Map<Long, List<InvoiceLinkRef>> bySettle) {
        for (InvoiceLinkRef link : links) {
            byInvoice.computeIfAbsent(link.invoiceId(), k -> new ArrayList<>()).add(link);
            bySettle.computeIfAbsent(link.settleId(), k -> new ArrayList<>()).add(link);
        }
    }

    private static void indexReceipts(List<ReceiptRef> receipts,
            Map<Long, List<ReceiptRef>> byReceivable) {
        for (ReceiptRef r : receipts) {
            byReceivable.computeIfAbsent(r.receivableId(), k -> new ArrayList<>()).add(r);
        }
    }

    private static List<ReceiptFact> receiptFacts(List<ReceiptRef> receipts,
            Map<Long, ReceivableRef> receivableById) {
        List<ReceiptFact> facts = new ArrayList<>();
        for (ReceiptRef r : receipts) {
            ReceivableRef ar = receivableById.get(r.receivableId());
            Long projectId = r.projectId() != null ? r.projectId() : ar == null ? null : ar.projectId();
            facts.add(new ReceiptFact(r.id(), r.receivableId(), r.receivableCode(), r.customerId(),
                    projectId, r.amount(), r.receivedOn(), r.batchId(), r.source(),
                    r.operatorName(), r.createdAt(), false, SettleReconcileConstants.VERIFIED));
        }
        return facts;
    }

    /** ticket 05 存量已回款应收无 receipt 行: 按 received_on 事实补入并标待核实; 缺到账日不入月计 */
    private static void addLegacyReceipts(List<ReceivableRef> receivables,
            Map<Long, List<ReceiptRef>> receiptsByReceivable, List<ReceiptFact> facts,
            List<ReceiptFact> unattributed) {
        for (ReceivableRef r : receivables) {
            boolean paid = Integer.valueOf(SettleReconcileConstants.RECEIVABLE_PAID_STATUS)
                    .equals(r.status());
            if (!paid || receiptsByReceivable.containsKey(r.id())) {
                continue;
            }
            ReceiptFact legacy = new ReceiptFact(null, r.id(), r.code(), r.customerId(),
                    r.projectId(), r.amount(), r.receivedOn(), null,
                    SettleReconcileConstants.RECEIPT_LEGACY, "", r.createdAt(), true,
                    SettleReconcileConstants.PENDING_VERIFY);
            if (r.receivedOn() == null) {
                unattributed.add(legacy);
            } else {
                facts.add(legacy);
            }
        }
    }

    private Map<Long, String> supplierCodes(SettlePayableSource.Snapshot payable) {
        Map<Long, String> out = new LinkedHashMap<>();
        for (Long supId : payable.supplierNames.keySet()) {
            out.put(supId, projectNoQuery.supNo(supId));
        }
        return out;
    }
}
