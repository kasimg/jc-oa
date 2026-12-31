package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.permission.BootstrapKeys;
import com.jc.oa.common.permission.PointGate;
import com.jc.oa.common.permission.ReadGate;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.settle.SettleReconcileConstants;
import com.jc.oa.settle.dto.ReconcileExportRequest;
import com.jc.oa.settle.dto.ReconcileLedgerRowView;
import com.jc.oa.settle.dto.SettleSupplierBalanceView;
import com.jc.oa.settle.service.SettleReconcileDashboardSupport.RowData;
import com.jc.oa.settle.service.support.SettleReconcileExportXlsxSupport;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 对账看板导出服务 (POST /api/reconcile/export, ticket 09):
 * 与页面同口径 (月度趋势/客户汇总/供应商汇总/项目明细四 sheet), 同筛选与服务端读闸
 * (范围行裁 + hiddenColumns 字段脱敏); 汇总从脱敏后的行现算, 隐藏列不入表头/行/合计;
 * 供应商实际未付余额只在供应商 sheet 汇总, 不混入项目/客户 sheet.
 */
@Service
@RequiredArgsConstructor
public class SettleReconcileExportService {

    private final ReadGate gate;
    private final PointGate pointGate;
    private final RoleViewSource roles;
    private final SettleReconcileValidator validator;
    private final SettleReconcileLedgerQueryService ledgerService;
    private final SettleSupplierBalancesQueryService supplierService;

    private record LedgerExport(List<ReconcileLedgerRowView> rows, List<String> hidden) {
    }

    private record SupplierExport(List<SettleSupplierBalanceView> rows, List<String> hidden) {
    }

    /** 导出产物: xlsx 字节 + 建议文件名 (下载头同源) */
    public record ExportFile(byte[] bytes, String fileName) {
    }

    @Transactional(readOnly = true)
    public ExportFile export(ReconcileExportRequest req) {
        RoleView role = validator.exportRole(roles.current());
        ReconcileExportRequest r = req == null ? emptyRequest() : req;
        LedgerExport ledger = validator.exportLedgerRead(ledgerExport(role, r));
        Set<String> hidden = new HashSet<>(ledger.hidden());
        List<ReconcileLedgerRowView> filtered = SettleReconcileExportFilterSupport
                .filterAndSort(ledger.rows(), hidden, r);
        List<RowData> rows = filtered.stream()
                .map(row -> SettleReconcileDashboardSupport.rowOf(row, hidden)).toList();
        SupplierExport supplier = supplierExport(role, r);
        List<SettleSupplierBalanceView> suppliers = supplier == null || supplier.rows() == null
                ? List.of() : supplier.rows();
        Set<String> supplierHidden = supplier == null ? Set.of() : new HashSet<>(supplier.hidden());
        byte[] bytes = SettleReconcileExportXlsxSupport.build(
                SettleReconcileExportSheetSupport.build(rows, hidden, suppliers, supplierHidden));
        return new ExportFile(bytes,
                String.format(SettleReconcileConstants.EXPORT_FILE_FMT, OaTime.today()));
    }

    private LedgerExport ledgerExport(RoleView role, ReconcileExportRequest r) {
        List<ReconcileLedgerRowView> rows = ledgerService.ledger(r.from(), r.to(), r.month(), r.project(),
                r.customer(), r.industry(), r.tag(), r.owner(), r.invoicingEntity(), r.payerEntity());
        return gate.pageByProjectTabs(SettleReconcileConstants.KEY_LEDGER, rows, role, pointGate,
                (narrowed, hidden) -> narrowed == null ? null : new LedgerExport(castLedger(narrowed),
                        hidden.getOrDefault(SettleReconcileConstants.KEY_LEDGER, List.of())));
    }

    private SupplierExport supplierExport(RoleView role, ReconcileExportRequest r) {
        if (role != null && !role.supplierSession() && !pointGate.holds("act:settle.balance.view")) {
            return new SupplierExport(null, List.of());
        }
        List<SettleSupplierBalanceView> rows = supplierService.supplierBalances(
                new SettleSupplierBalanceQuery(r.from(), r.to(),
                        r.month(), null, r.payerEntity(), r.project(), r.customer()));
        return gate.page(BootstrapKeys.SETTLE_SUPPLIER_BALANCES, rows, role, (narrowed, hidden) ->
                new SupplierExport(narrowed == null ? null : castSupplier(narrowed),
                        hidden.getOrDefault(BootstrapKeys.SETTLE_SUPPLIER_BALANCES, List.of())));
    }

    @SuppressWarnings("unchecked")
    private static List<ReconcileLedgerRowView> castLedger(Object narrowed) {
        return (List<ReconcileLedgerRowView>) narrowed;
    }

    @SuppressWarnings("unchecked")
    private static List<SettleSupplierBalanceView> castSupplier(Object narrowed) {
        return (List<SettleSupplierBalanceView>) narrowed;
    }

    private static ReconcileExportRequest emptyRequest() {
        return new ReconcileExportRequest(null, null, null, null, null, null, null, null, null, null);
    }
}
