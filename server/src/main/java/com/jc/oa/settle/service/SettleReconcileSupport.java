package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleCustomerEntity;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapping.SettleCustomerPeriodMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * 项目月度对账台账口径纯规则 (ticket 08): 行元数据快照/主档回落、待核实标注、筛选匹配、
 * 金额字符串与差额口径 (客户侧缺失 null, 已保存零元 "0.00")。
 */
final class SettleReconcileSupport {

    private SettleReconcileSupport() {
    }

    /** 查询筛选条件 (空串不筛) */
    record Filters(String project, String customer, String industry, String tag, String owner,
            String invoicingEntity, String payerEntity) {

        static Filters of(String project, String customer, String industry, String tag, String owner,
                String invoicingEntity, String payerEntity) {
            return new Filters(OaTexts.trim(project), OaTexts.trim(customer),
                    OaTexts.trim(industry), OaTexts.trim(tag), OaTexts.trim(owner),
                    OaTexts.trim(invoicingEntity), OaTexts.trim(payerEntity));
        }
    }

    /** 行归属元数据 (业务发生时结算快照; 无结算快照的月份不拿当前主档填补历史归属, 标待核实) */
    record Metadata(String projectName, String customer, String customerName, String customerShort,
            String industry, List<String> tags, String owner, List<String> owners, String pm,
            String metadataSource, List<String> pendingVerify, boolean needsVerify) {
    }

    static String projectCode(SettleReconcileSource.Snapshot snap, Long projectId) {
        LedgerProjectRef p = projectId == null ? null : snap.projectById.get(projectId);
        return p == null ? EMPTY : OaTexts.text(p.pcode());
    }

    static LedgerProjectRef project(SettleReconcileSource.Snapshot snap, String code) {
        return snap.projectByCode.get(code);
    }

    static Metadata metadata(SettleReconcileSource.Snapshot snap, String projCode, String month,
            List<SettleCustomerEntity> headers, List<SettleReconcileSource.ReceiptFact> receipts) {
        LedgerProjectRef master = project(snap, projCode);
        Metadata base = headers.isEmpty() ? inheritedMetadata(snap, master, month)
                : snapshotMetadata(headers, master);
        Set<String> pending = new LinkedHashSet<>(base.pendingVerify());
        for (SettleReconcileSource.ReceiptFact fact : receipts) {
            if (fact.legacy()) {
                pending.add(SettleReconcileConstants.VERIFY_RECEIPT);
            }
        }
        return new Metadata(base.projectName(), base.customer(), base.customerName(),
                base.customerShort(), base.industry(), base.tags(), base.owner(), base.owners(),
                base.pm(), base.metadataSource(), new ArrayList<>(pending), !pending.isEmpty());
    }

    /** 当月无结算: 优先继承同项目历史最近一期快照 (不晚于当月的最近一期, 早于最早一期取最早一期) */
    private static Metadata inheritedMetadata(SettleReconcileSource.Snapshot snap,
            LedgerProjectRef master, String month) {
        if (master == null || master.pid() == null) {
            return unknownMetadata(null);
        }
        List<SettleCustomerEntity> history = historyOf(snap, master.pid());
        return history.isEmpty() ? unknownMetadata(master)
                : snapshotMetadata(List.of(pickSnapshot(history, month)), master);
    }

    private static List<SettleCustomerEntity> historyOf(SettleReconcileSource.Snapshot snap,
            Long projectId) {
        List<SettleCustomerEntity> out = new ArrayList<>();
        for (SettleCustomerEntity head : snap.customerHeaders) {
            if (projectId.equals(head.getProjectId())) {
                out.add(head);
            }
        }
        return out;
    }

    private static SettleCustomerEntity pickSnapshot(List<SettleCustomerEntity> history,
            String month) {
        SettleCustomerEntity picked = null;
        for (SettleCustomerEntity head : history) {
            if (!OaTexts.hasText(month)
                    || OaTexts.text(head.getPeriod()).compareTo(month) <= 0) {
                picked = head;
            }
        }
        return picked == null ? history.get(0) : picked;
    }

    /** 历史上从未有客户结算快照: 客户回落主档便于汇总筛选, 负责人/行业/标签缺事实依据留空待核实 */
    private static Metadata unknownMetadata(LedgerProjectRef p) {
        String projectName = p == null ? EMPTY : OaTexts.text(p.pname());
        String pm = p == null ? EMPTY : OaTexts.text(p.pm());
        String customer = p == null || p.customerId() == null ? EMPTY
                : String.valueOf(p.customerId());
        String customerName = p == null ? EMPTY : OaTexts.text(p.customerName());
        String customerShort = p == null ? EMPTY : OaTexts.text(p.customerShort());
        List<String> pending = List.of(SettleReconcileConstants.VERIFY_OWNER,
                SettleReconcileConstants.VERIFY_INDUSTRY, SettleReconcileConstants.VERIFY_TAGS);
        return new Metadata(projectName, customer, customerName, customerShort, EMPTY, List.of(),
                EMPTY, List.of(), pm, SettleReconcileConstants.META_MASTER, pending, true);
    }

    private static Metadata snapshotMetadata(List<SettleCustomerEntity> headers,
            LedgerProjectRef master) {
        SettleCustomerEntity latest = headers.get(headers.size() - 1);
        Set<String> tags = new LinkedHashSet<>();
        Set<String> pending = new LinkedHashSet<>();
        for (SettleCustomerEntity head : headers) {
            tags.addAll(SettleCustomerPeriodMapping.tagsOf(head.getSnapshotTags()));
            pending.addAll(SettleCustomerPeriodMapping.pendingVerify(head));
        }
        List<String> owners = SettleCustomerPeriodMapping.ownersOf(latest.getSnapshotOwners(),
                latest.getSnapshotOwner());
        String owner = SettleCustomerPeriodMapping.primaryOwner(owners);
        String projectName = OaTexts.text(latest.getSnapshotProjectName());
        if (!OaTexts.hasText(projectName) && master != null) {
            projectName = OaTexts.text(master.pname());
        }
        return new Metadata(projectName,
                latest.getSnapshotCustomerId() == null ? EMPTY
                        : String.valueOf(latest.getSnapshotCustomerId()),
                OaTexts.text(latest.getSnapshotCustomerName()),
                OaTexts.text(latest.getSnapshotCustomerShort()),
                OaTexts.text(latest.getSnapshotIndustry()), new ArrayList<>(tags), owner, owners,
                OaTexts.text(latest.getSnapshotPm()), SettleReconcileConstants.META_SNAPSHOT,
                new ArrayList<>(pending), !pending.isEmpty());
    }

    /** 元数据/项目筛选 (项目编号精确, 其余包含匹配; 空串不筛) */
    static boolean matches(Metadata meta, String projCode, Filters f) {
        return projectOk(projCode, f.project()) && customerOk(meta, f.customer())
                && industryOk(meta, f.industry()) && tagOk(meta, f.tag()) && ownerOk(meta, f.owner());
    }

    private static boolean projectOk(String projCode, String filter) {
        return filter.isEmpty() || filter.equals(projCode);
    }

    private static boolean customerOk(Metadata meta, String filter) {
        return filter.isEmpty()
                || containsAny(filter, meta.customer(), meta.customerName(), meta.customerShort());
    }

    private static boolean industryOk(Metadata meta, String filter) {
        return filter.isEmpty() || meta.industry().toLowerCase().contains(filter.toLowerCase());
    }

    private static boolean tagOk(Metadata meta, String filter) {
        return filter.isEmpty() || meta.tags().stream()
                .anyMatch(t -> t.toLowerCase().contains(filter.toLowerCase()));
    }

    private static boolean ownerOk(Metadata meta, String filter) {
        return filter.isEmpty() || containsAny(filter, meta.owner(), String.join(",", meta.owners()));
    }

    static boolean invoiceMatches(InvoiceRef inv, String entityFilter) {
        return entityFilter.isEmpty() || containsAny(entityFilter, inv.sellerName(), inv.sellerTaxId());
    }

    static boolean projectMatches(LedgerProjectRef p, String proj, String customer) {
        if (p == null) {
            return false;
        }
        if (!proj.isEmpty() && !proj.equals(p.pcode())) {
            return false;
        }
        return customer.isEmpty() || containsAny(customer,
                p.customerId() == null ? EMPTY : String.valueOf(p.customerId()),
                p.customerName(), p.customerShort());
    }

    static boolean containsAny(String filter, String... values) {
        String needle = filter.toLowerCase();
        for (String value : values) {
            if (value != null && value.toLowerCase().contains(needle)) {
                return true;
            }
        }
        return false;
    }

    static BigDecimal sumHeaders(List<SettleCustomerEntity> headers) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleCustomerEntity head : headers) {
            total = total.add(OaTexts.nvl(head.getAmountTotal()));
        }
        return total;
    }

    static BigDecimal sumInvoices(List<InvoiceRef> invoices) {
        BigDecimal total = BigDecimal.ZERO;
        for (InvoiceRef inv : invoices) {
            total = total.add(OaTexts.nvl(inv.amountIncl()));
        }
        return total;
    }

    static BigDecimal sumReceipts(List<SettleReconcileSource.ReceiptFact> receipts) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleReconcileSource.ReceiptFact fact : receipts) {
            total = total.add(OaTexts.nvl(fact.amount()));
        }
        return total;
    }

    static BigDecimal sumApplies(SettleReconcileSource.Snapshot snap,
            List<SettleApplyEntity> applies, boolean settledOnly) {
        BigDecimal total = BigDecimal.ZERO;
        for (SettleApplyEntity apply : applies) {
            if (SettleReconcilePayableSupport.settled(apply) == settledOnly) {
                total = total.add(SettleReconcilePayableSupport.applyTotal(snap, apply));
            }
        }
        return total;
    }

    static BigDecimal cents(BigDecimal value) {
        return OaMoneyUtils.cents(value);
    }

    static String money(BigDecimal value) {
        return SettleMapping.moneyOut(value);
    }

    static String diffMoney(BigDecimal left, BigDecimal right) {
        return SettleMapping.moneyOut(OaTexts.nvl(left).subtract(OaTexts.nvl(right)));
    }

    static ReconcileLedgerRowView rowView(String month, String proj, Metadata meta, boolean settled,
            BigDecimal receivable, BigDecimal invoiced, BigDecimal received, BigDecimal payable,
            BigDecimal pending, BigDecimal paid, BigDecimal unsettled, BigDecimal otherPayable,
            BigDecimal internalBaseCost) {
        BigDecimal projectPayable = OaMoneyUtils.cents(payable.add(otherPayable));
        BigDecimal baseCost = OaMoneyUtils.cents(internalBaseCost);
        BigDecimal balance = OaMoneyUtils.subtract(
                OaMoneyUtils.subtract(receivable, projectPayable), baseCost);
        String state = settled ? SettleReconcileConstants.SETTLED : SettleReconcileConstants.UNSETTLED;
        return new ReconcileLedgerRowView(month, proj, meta.projectName(), meta.customer(),
                meta.customerName(), meta.customerShort(), meta.industry(), meta.tags(), meta.owner(),
                meta.owners(), meta.pm(), meta.metadataSource(), meta.needsVerify(),
                meta.pendingVerify(), settled, state,
                settled ? money(receivable) : null, money(invoiced), money(received),
                money(payable), money(pending), money(paid),
                settled ? diffMoney(receivable, paid) : null, diffMoney(received, paid),
                settled ? diffMoney(receivable, payable) : null, money(otherPayable),
                money(projectPayable), money(baseCost), settled ? money(balance) : null,
                money(unsettled));
    }
}
