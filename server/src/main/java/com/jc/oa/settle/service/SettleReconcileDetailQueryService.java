package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.trail.dto.TimelineQuery;
import com.jc.oa.common.trail.dto.TimelineRowView;
import com.jc.oa.common.trail.service.BizTrailQueryService;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.InternalBaseItem;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.InvoicesView;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.ReceivablesView;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.SettlementView;
import com.jc.oa.settle.dto.ReconcileLedgerDetailView.SupplierView;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.dto.SettleCustomerPeriodView;
import com.jc.oa.settle.mapper.SettleInternalCostRefMapper.InternalSettleRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.InvoiceRef;
import com.jc.oa.settle.mapper.SettleReconcileRefMapper.LedgerProjectRef;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 项目月度对账台账来源下钻服务 (GET /api/reconcileLedgerDetail, ticket 08):
 * 返回行快照 (同套字段脱敏) + 客户结算期/发票/应收回款 + 供应商执行/结算单/付款流水 + 统一业务时间线.
 * 与列表共用读键 reconcileLedger; 非金额角色 (项目经理) 不下发客户敏感分节, 时间线由 BizTrailQueryService 同步裁行脱敏.
 */
@Transactional(readOnly = true)
@Service
@RequiredArgsConstructor
public class SettleReconcileDetailQueryService {

    private final SettleReconcileSource source;
    private final SettleReconcileValidator validator;
    private final SettleReconcileLedgerQueryService ledgerQuery;
    private final SettleCustomerPeriodQueryService periodQuery;
    private final SettleReconcileInvoiceAssembler invoiceAssembler;
    private final SettleReconcileSupplierAssembler supplierAssembler;
    private final BizTrailQueryService trailQuery;
    private final RoleViewSource roleViews;

    public List<ReconcileLedgerDetailView> detail(String projectRaw, String monthRaw) {
        String project = validator.project(projectRaw);
        String month = validator.month(monthRaw);
        SettleReconcileSource.Snapshot snap = source.load();
        LedgerProjectRef ref = snap.projectByCode.get(project);
        if (ref == null || ref.pid() == null) {
            return List.of();
        }
        List<ReconcileLedgerRowView> rows = ledgerQuery.ledger(month, month, null, project,
                null, null, null, null, null, null);
        if (rows.isEmpty()) {
            return List.of();
        }
        ReconcileLedgerRowView row = rows.get(0);
        RoleView role = roleViews.current();
        boolean customerVisible = role != null && role.money() && !role.supplierSession();
        SettlementView settlement = null;
        InvoicesView invoices = null;
        ReceivablesView receivables = null;
        if (customerVisible) {
            List<SettleCustomerPeriodView> periods = periodQuery.periodViews(ref.pid(), month);
            settlement = settlement(periods, row);
            invoices = invoiceAssembler.invoices(snap, ref.pid(), month);
            receivables = invoiceAssembler.receivables(snap, ref, month, invoiceIds(snap, ref.pid(), month));
        }
        SupplierView supplier = supplierAssembler.supplier(snap, ref.pid(), month);
        List<InternalBaseItem> internalBases = internalBases(snap, ref.pid(), month);
        List<TimelineRowView> timeline = timeline(project, role);
        return List.of(new ReconcileLedgerDetailView(month, project, row.projectName(), row,
                customerVisible, settlement, invoices, receivables, supplier, internalBases,
                timeline));
    }

    private static List<InternalBaseItem> internalBases(SettleReconcileSource.Snapshot snap,
            Long projectId, String month) {
        List<InternalBaseItem> out = new ArrayList<>();
        for (InternalSettleRef item : snap.internalSettlements) {
            if (projectId.equals(item.projectId())
                    && month.equals(OaTexts.trim(item.attributionMonth()))) {
                out.add(new InternalBaseItem(
                        item.id() == null ? "" : String.valueOf(item.id()),
                        item.baseId() == null ? "" : String.valueOf(item.baseId()),
                        OaTexts.text(item.baseName()), month,
                        item.activeLineCount() == null ? 0 : item.activeLineCount(),
                        SettleMapping.moneyOut(item.amountTotal())));
            }
        }
        return out;
    }

    private static SettlementView settlement(List<SettleCustomerPeriodView> periods,
            ReconcileLedgerRowView row) {
        BigDecimal total = BigDecimal.ZERO;
        Set<String> pending = new LinkedHashSet<>();
        for (SettleCustomerPeriodView period : periods) {
            total = total.add(OaTexts.nvl(OaTexts.num(period.amount())));
            pending.addAll(period.pendingVerify());
        }
        return new SettlementView(row.customerSettled(), row.customerSettlementState(),
                !pending.isEmpty(), new ArrayList<>(pending), SettleMapping.moneyOut(total), periods);
    }

    private static Set<Long> invoiceIds(SettleReconcileSource.Snapshot snap, Long projectId,
            String month) {
        Set<Long> ids = new LinkedHashSet<>();
        for (InvoiceRef inv : snap.invoices) {
            if (projectId.equals(inv.projectId())
                    && month.equals(SettlePayableSupport.monthOf(inv.issuedOn()))) {
                ids.add(inv.id());
            }
        }
        return ids;
    }

    private List<TimelineRowView> timeline(String project, RoleView role) {
        return trailQuery.timeline(
                TimelineQuery.of(project, null, null, null, null, null, null), role);
    }
}
