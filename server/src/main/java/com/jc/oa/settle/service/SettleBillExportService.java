package com.jc.oa.settle.service;

import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.trim;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.common.permission.PermissionConstants;
import com.jc.oa.common.permission.ProjectRowsSource;
import com.jc.oa.common.permission.RoleView;
import com.jc.oa.common.permission.RoleViewSource;
import com.jc.oa.common.permission.ScopeRules;
import com.jc.oa.project.service.ProjectNoQuery;
import com.jc.oa.settle.SettleBillExportConstants;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBillExportRequest;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleBillApplyEntity;
import com.jc.oa.settle.entity.SettleBillEntity;
import com.jc.oa.settle.entity.SettleBillPaymentEntity;
import com.jc.oa.settle.mapper.SettleApplyMapper;
import com.jc.oa.settle.mapper.SettleBillApplyMapper;
import com.jc.oa.settle.mapper.SettleBillMapper;
import com.jc.oa.settle.mapper.SettleBillPaymentMapper;
import com.jc.oa.settle.mapping.SettleMapping;
import com.jc.oa.settle.service.support.SettleBillExportXlsxSupport;
import com.jc.oa.settle.service.support.SettleBillExportXlsxSupport.DetailRow;
import com.jc.oa.settle.service.support.SettleBillExportXlsxSupport.PaymentRow;
import com.jc.oa.settle.service.support.SettleBillExportXlsxSupport.SummaryRow;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Pattern;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 结算单导出 (POST /api/settle/bill-export, 写点复用 bill.note): 三 sheet xlsx ——
 * 明细一申请一行 (同单多申请多行、单信息列合并; 无申请单出一行空申请格),
 * 汇总供应商×付款月×打款公司 + 合计行 (排除已退回), 付款历史一笔登记一行 (无登记不出行)。
 * 筛选四条件与页面筛选卡同判据 (kw/state/month/payer), 跨页全量; 排序照页面 payMonth 倒序。
 * 单上已付 = paid_amount (封顶 amount), 待付 = amount - paid; 月中/月末分解不进导出 (2026-12-13 拍板)。
 */
@Service
@RequiredArgsConstructor
public class SettleBillExportService {

    // 与 Web String.trim() 同口径，含全角空格与不换行空格。
    private static final Pattern KEYWORD_EDGE_SPACE = Pattern.compile(
            "^[\\p{Z}\\t-\\r\\uFEFF]+|[\\p{Z}\\t-\\r\\uFEFF]+$");

    private final SettleBillMapper billMapper;
    private final SettleBillApplyMapper billApplyMapper;
    private final SettleApplyMapper applyMapper;
    private final SettleBillPaymentMapper paymentMapper;
    private final SettleLookupService lookup;
    private final SettleBillExportValidator exportValidator;
    private final RoleViewSource roles;
    private final ProjectRowsSource projectRows;
    private final ProjectNoQuery projectNoQuery;

    /** 导出产物: xlsx 字节 + 建议文件名 (下载头同源) */
    public record ExportFile(byte[] bytes, String fileName) {
    }

    /** 汇总累加器 (供应商×付款月×打款公司键) */
    private static final class Acc {
        private String supplier;
        private String payMonth;
        private String payer;
        private int count;
        private BigDecimal amount = BigDecimal.ZERO;
        private BigDecimal paid = BigDecimal.ZERO;
        private BigDecimal unpaid = BigDecimal.ZERO;
    }

    @Transactional(readOnly = true)
    public ExportFile export(SettleBillExportRequest req) {
        RoleView role = exportValidator.checkRole(roles.current());
        boolean fullScope = PermissionConstants.SCOPE_ALL.equals(role.scope());
        Set<String> visible = fullScope ? Set.of() : ScopeRules.visibleProjectIds(
                projectRows.projectRows(), role.nickname(), role.base());
        List<SettleBillEntity> bills = filterBills(req);
        if (!fullScope) {
            bills = scopeRows(bills, visible);
        }
        Map<Long, String> sups = lookup.supplierNames();
        Map<Long, String> projs = lookup.projectCodes();
        Map<Long, List<SettleApplyEntity>> applies = appliesOf(bills);
        Predicate<String> projectVisible = code -> fullScope || visible.contains(code);
        String keyword = KEYWORD_EDGE_SPACE.matcher(OaTexts.text(req.kw())).replaceAll(EMPTY).toLowerCase(Locale.ROOT);
        if (!keyword.isEmpty()) {
            Predicate<SettleApplyEntity> linkedMatch = linkedApplySearch(keyword, projs, projectVisible);
            bills = bills.stream().filter(b -> matchesKeyword(b, sups, keyword)
                    || applies.getOrDefault(b.getId(), List.of()).stream().anyMatch(linkedMatch)).toList();
        }
        bills = SettleBillExportFilterSupport.filterAndSort(bills, sups, applies, req);
        return buildFile(bills, sups, projs, applies);
    }

    private ExportFile buildFile(List<SettleBillEntity> bills, Map<Long, String> sups, Map<Long, String> projs,
            Map<Long, List<SettleApplyEntity>> applies) {
        Map<Long, List<SettleBillPaymentEntity>> payments = paymentsOf(bills);
        List<DetailRow> details = new ArrayList<>();
        List<PaymentRow> paymentRows = new ArrayList<>();
        Map<String, Acc> accs = new LinkedHashMap<>();
        for (SettleBillEntity b : bills) {
            String supName = sups.getOrDefault(b.getSupplierId(), EMPTY);
            BigDecimal total = nvl(b.getAmount());
            BigDecimal paid = nvl(b.getPaidAmount()).min(total);
            addDetailRows(details, b, supName, total, paid, applies.getOrDefault(b.getId(), List.of()), projs);
            addPaymentRows(paymentRows, b, supName, total, paid, payments.getOrDefault(b.getId(), List.of()));
            if (Integer.valueOf(SettleConstants.BILL_STATUS_RETURNED).equals(b.getStatus())) {
                continue;
            }
            Acc acc = accs.computeIfAbsent(b.getSupplierId() + SettleConstants.SEP_BAR + b.getPayMonth()
                    + SettleConstants.SEP_BAR + b.getPayerName(), k -> new Acc());
            acc.supplier = supName;
            acc.payMonth = OaTexts.text(b.getPayMonth());
            acc.payer = OaTexts.text(b.getPayerName());
            acc.count++;
            acc.amount = acc.amount.add(total);
            acc.paid = acc.paid.add(paid);
            acc.unpaid = acc.amount.subtract(acc.paid);
        }
        List<SummaryRow> summary = accs.values().stream()
                .sorted(Comparator.comparing((Acc a) -> a.payMonth).reversed()
                        .thenComparing(a -> a.supplier).thenComparing(a -> a.payer))
                .map(a -> new SummaryRow(a.supplier, a.payMonth, a.payer, a.count, a.amount, a.paid, a.unpaid))
                .toList();
        byte[] bytes = SettleBillExportXlsxSupport.build(details, summary, paymentRows);
        return new ExportFile(bytes, String.format(SettleBillExportConstants.FMT_EXPORT_FILE, OaTime.today()));
    }

    /** 状态按中文态词反解，未选状态时导出排除已退回。 */
    private List<SettleBillEntity> filterBills(SettleBillExportRequest req) {
        String state = trim(req.state());
        String month = trim(req.month());
        String payer = trim(req.payer());
        Integer stateCode = exportValidator.stateCode(state);
        boolean keepReturned = stateCode == null
                && SettleBillExportFilterSupport.hasStateColFilter(req.colFilters());
        return billMapper.selectList(Wrappers.<SettleBillEntity>lambdaQuery()
                .eq(stateCode != null, SettleBillEntity::getStatus, stateCode)
                .ne(stateCode == null && !keepReturned, SettleBillEntity::getStatus, SettleConstants.BILL_STATUS_RETURNED)
                .eq(!month.isEmpty(), SettleBillEntity::getPayMonth, month)
                .eq(!payer.isEmpty(), SettleBillEntity::getPayerName, payer)
                .orderByDesc(SettleBillEntity::getPayMonth).orderByDesc(SettleBillEntity::getId));
    }

    private List<SettleBillEntity> scopeRows(List<SettleBillEntity> rows, Set<String> visible) {
        Map<Long, List<String>> billProjects = lookup.billProjectCodes();
        return rows.stream().filter(b -> billProjects.getOrDefault(b.getId(), List.of()).stream()
                .anyMatch(visible::contains)).toList();
    }

    private boolean matchesKeyword(SettleBillEntity bill, Map<Long, String> suppliers, String keyword) {
        String supplier = suppliers.get(bill.getSupplierId());
        if (supplier == null) {
            supplier = projectNoQuery.supNo(bill.getSupplierId());
        }
        return containsKeyword(bill.getCode(), keyword) || containsKeyword(supplier, keyword)
                || containsKeyword(bill.getPayerName(), keyword);
    }

    /** 整单可见只需一个项目命中。搜索关联字段时，每张申请须通过自己的项目范围校验。 */
    private Predicate<SettleApplyEntity> linkedApplySearch(String keyword, Map<Long, String> projectCodes,
            Predicate<String> projectVisible) {
        Map<String, String> names = lookup.projectNamesByCode();
        return apply -> {
            String code = projectCodes.getOrDefault(apply.getProjectId(), EMPTY);
            return projectVisible.test(code) && (containsKeyword(names.get(code), keyword)
                    || containsKeyword(apply.getInitiatorName(), keyword));
        };
    }

    private static boolean containsKeyword(String value, String keyword) {
        return OaTexts.text(value).toLowerCase(Locale.ROOT).contains(keyword);
    }

    /** 明细: 一申请一行 (单信息重复); 无申请单 (财务退回后 applies 清空) 出一行空申请格, 单不丢 */
    private void addDetailRows(List<DetailRow> out, SettleBillEntity b, String supName,
            BigDecimal total, BigDecimal paid, List<SettleApplyEntity> linked, Map<Long, String> projs) {
        if (linked.isEmpty()) {
            out.add(detailRow(b, supName, total, paid, null, projs));
            return;
        }
        for (SettleApplyEntity a : linked) {
            out.add(detailRow(b, supName, total, paid, a, projs));
        }
    }

    private DetailRow detailRow(SettleBillEntity b, String supName, BigDecimal total, BigDecimal paid,
            SettleApplyEntity a, Map<Long, String> projs) {
        return new DetailRow(billNo(b), supName, OaTexts.text(b.getPayerName()), OaTexts.text(b.getPayMonth()),
                String.join(SettleConstants.SEP_DUNHAO, OaJsonb.readStrList(b.getPeriods())),
                SettleMapping.billStateText(b.getStatus()),
                total, paid, total.subtract(paid),
                a == null ? EMPTY : a.getCode(),
                a == null ? EMPTY : projs.getOrDefault(a.getProjectId(), EMPTY),
                a == null ? EMPTY : OaTexts.text(a.getPeriod()),
                a == null ? EMPTY : SettleMapping.wayText(a.getPayWay()),
                a == null ? EMPTY : SettleMapping.stateText(a.getStatus()),
                a == null ? null : nvl(a.getAmountTotal()),
                a == null ? EMPTY : OaTexts.text(a.getInitiatorName()));
    }

    /** 付款历史: 一笔登记一行 (台账登记正序), 单信息重复 */
    private void addPaymentRows(List<PaymentRow> out, SettleBillEntity b, String supName,
            BigDecimal total, BigDecimal paid, List<SettleBillPaymentEntity> linked) {
        for (SettleBillPaymentEntity p : linked) {
            out.add(new PaymentRow(billNo(b), supName, OaTexts.text(b.getPayerName()), OaTexts.text(b.getPayMonth()),
                    SettleMapping.billStateText(b.getStatus()), total, paid, total.subtract(paid),
                    String.valueOf(p.getPayDate()), nvl(p.getAmount()), OaTexts.text(p.getOperatorName()),
                    OaTexts.text(p.getNote()), SettleMapping.minute(p.getCreatedAt())));
        }
    }

    /** 单号格: 补结算带尾标 (页面/CSV 导出同款) */
    private static String billNo(SettleBillEntity b) {
        return b.getCode() + (Boolean.TRUE.equals(b.getIsSupplement()) ? SettleConstants.GEN_SUPPLEMENT : EMPTY);
    }

    /** 挂单申请批量装载 (link id 序 = 并入顺序, 照读侧 applies 口径) */
    private Map<Long, List<SettleApplyEntity>> appliesOf(List<SettleBillEntity> bills) {
        if (bills.isEmpty()) {
            return Map.of();
        }
        List<SettleBillApplyEntity> links = billApplyMapper.selectList(Wrappers.<SettleBillApplyEntity>lambdaQuery()
                .in(SettleBillApplyEntity::getBillId, bills.stream().map(SettleBillEntity::getId).toList())
                .orderByAsc(SettleBillApplyEntity::getId));
        if (links.isEmpty()) {
            return Map.of();
        }
        Map<Long, SettleApplyEntity> byId = new LinkedHashMap<>();
        for (SettleApplyEntity a : applyMapper.selectBatchIds(
                links.stream().map(SettleBillApplyEntity::getApplyId).distinct().toList())) {
            byId.put(a.getId(), a);
        }
        Map<Long, List<SettleApplyEntity>> out = new LinkedHashMap<>();
        for (SettleBillApplyEntity l : links) {
            SettleApplyEntity a = byId.get(l.getApplyId());
            if (a != null) {
                out.computeIfAbsent(l.getBillId(), k -> new ArrayList<>()).add(a);
            }
        }
        return out;
    }

    /** 付款台账批量装载 (登记正序 = id ASC) */
    private Map<Long, List<SettleBillPaymentEntity>> paymentsOf(List<SettleBillEntity> bills) {
        if (bills.isEmpty()) {
            return Map.of();
        }
        Map<Long, List<SettleBillPaymentEntity>> out = new LinkedHashMap<>();
        for (SettleBillPaymentEntity p : paymentMapper.selectList(Wrappers.<SettleBillPaymentEntity>lambdaQuery()
                .in(SettleBillPaymentEntity::getBillId, bills.stream().map(SettleBillEntity::getId).toList())
                .orderByAsc(SettleBillPaymentEntity::getId))) {
            out.computeIfAbsent(p.getBillId(), k -> new ArrayList<>()).add(p);
        }
        return out;
    }
}