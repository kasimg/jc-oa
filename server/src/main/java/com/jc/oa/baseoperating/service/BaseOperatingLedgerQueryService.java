package com.jc.oa.baseoperating.service;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.baseoperating.BaseOperatingConstants;
import com.jc.oa.baseoperating.dto.BaseExpenseRowView;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerExportRequest;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerExportView;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerRecordView;
import com.jc.oa.baseoperating.dto.BaseOperatingLedgerSummaryView;
import com.jc.oa.baseoperating.entity.BaseInternalSettlementEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingAdjustmentEntity;
import com.jc.oa.baseoperating.entity.BaseOperatingExpenseEntity;
import com.jc.oa.baseoperating.mapper.BaseExpensePaymentMapper.PaymentAggRow;
import com.jc.oa.baseoperating.mapper.BaseInternalSettlementMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingAdjustmentMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper;
import com.jc.oa.baseoperating.mapper.BaseOperatingBaseRefMapper.BaseRow;
import com.jc.oa.baseoperating.mapper.BaseOperatingExpenseMapper;
import com.jc.oa.baseoperating.mapping.BaseOperatingExpenseMapping;
import com.jc.oa.baseoperating.mapping.BaseOperatingLedgerMapping;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.sheet.CsvUtils;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView.PayBatchSummary;
import com.jc.oa.hros.payroll.dto.BasePayrollLedgerAggView.SealedGroupSummary;
import com.jc.oa.hros.payroll.service.PayrollBaseOperatingQuery;
import java.math.BigDecimal;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 基地经营原始台账查询与导出服务（受 baseoperating.view 与 BaseAccessScopeService 严格隔离；
 * 仅展示考勤组/发放批级人数与汇总，严禁向权限 1 暴露任何逐人工资记录或字段）。
 */
@Service
@Transactional(readOnly = true)
@RequiredArgsConstructor
public class BaseOperatingLedgerQueryService {

    private static final String EMPTY_MARK = "—";

    /** 台账查询结果 */
    public record LedgerQueryResult(List<BaseOperatingLedgerRecordView> rows, BaseOperatingLedgerSummaryView summary) {
    }

    private record LedgerFilter(String month, Long categoryId, String status, Boolean hasDiff,
            String recordType, String kwLower) {
    }

    private final BaseAccessScopeService accessScopeService;
    private final BaseOperatingAdjustmentValidator adjustmentValidator;
    private final BaseOperatingBaseRefMapper baseRefMapper;
    private final BaseInternalSettlementMapper settlementMapper;
    private final BaseOperatingExpenseMapper expenseMapper;
    private final BaseOperatingExpenseQueryService expenseQueryService;
    private final BaseOperatingAdjustmentMapper adjustmentMapper;
    private final PayrollBaseOperatingQuery payrollQuery;

    public LedgerQueryResult ledger(Long baseId, String month, Long categoryId, String status,
            Boolean hasDiff, String recordType, String kw) {
        accessScopeService.requireAnyPoint(BaseOperatingConstants.POINT_VIEW);
        String validMonth = adjustmentValidator.optionalValidMonth(month);
        Set<Long> allowed = accessScopeService.resolveFilterBaseIds(baseId);
        if (allowed.isEmpty()) {
            return new LedgerQueryResult(List.of(), BaseOperatingLedgerMapping.summarize(List.of()));
        }
        LedgerFilter filter = new LedgerFilter(validMonth, categoryId, OaTexts.trim(status), hasDiff,
                OaTexts.trim(recordType), OaTexts.trim(kw).toLowerCase(Locale.ROOT));
        List<BaseOperatingLedgerRecordView> filtered = collectAll(allowed, filter).stream()
                .filter(row -> matchesFilter(row, filter))
                .sorted(ledgerComparator())
                .toList();
        return new LedgerQueryResult(filtered, BaseOperatingLedgerMapping.summarize(filtered));
    }

    public BaseOperatingLedgerExportView exportCsv(BaseOperatingLedgerExportRequest req) {
        LedgerQueryResult result = req == null
                ? ledger(null, null, null, null, null, null, null)
                : ledger(req.baseId(), req.month(), req.categoryId(), req.status(),
                        req.hasDiff(), req.recordType(), req.kw());
        List<String> headers = List.of(
                "来源类型", "基地", "归属月", "单号/编号", "支出分类", "项目/考勤组/摘要",
                "金额（元）", "净实付（元）", "差额（元）", "人数", "状态", "经办/操作人", "时间/日期");
        List<List<String>> csvRows = new ArrayList<>(result.rows().size());
        for (BaseOperatingLedgerRecordView r : result.rows()) {
            csvRows.add(List.of(
                    OaTexts.text(r.recordTypeText()), OaTexts.text(r.baseName()),
                    OaTexts.text(r.attributionMonth()), OaTexts.firstNonBlank(r.code(), EMPTY_MARK),
                    OaTexts.firstNonBlank(r.categoryName(), EMPTY_MARK), OaTexts.firstNonBlank(r.title(), EMPTY_MARK),
                    OaMoneyUtils.moneyText(r.amount()),
                    r.netPaid() == null ? EMPTY_MARK : OaMoneyUtils.moneyText(r.netPaid()),
                    r.diffAmount() == null ? EMPTY_MARK : OaMoneyUtils.moneyText(r.diffAmount()),
                    r.headcount() == null ? EMPTY_MARK : String.valueOf(r.headcount()),
                    OaTexts.firstNonBlank(r.statusText(), EMPTY_MARK),
                    OaTexts.firstNonBlank(r.operatorName(), EMPTY_MARK),
                    OaTexts.firstNonBlank(r.occurredAt(), EMPTY_MARK)));
        }
        return new BaseOperatingLedgerExportView(CsvUtils.renderCsv(headers, csvRows), result.rows().size());
    }

    private List<BaseOperatingLedgerRecordView> collectAll(Set<Long> allowed, LedgerFilter filter) {
        List<BaseOperatingLedgerRecordView> out = new ArrayList<>();
        Map<Long, String> baseNames = baseNameMap();
        collectInternalSettlements(allowed, filter, out);
        collectPayrollSummaries(allowed, filter.month(), baseNames, out);
        collectExpenses(allowed, filter.month(), filter.categoryId(), out);
        collectAdjustments(allowed, filter.month(), filter.categoryId(), out);
        return out;
    }

    private void collectInternalSettlements(
            Set<Long> allowed, LedgerFilter filter, List<BaseOperatingLedgerRecordView> out) {
        LambdaQueryWrapper<BaseInternalSettlementEntity> query = Wrappers.<BaseInternalSettlementEntity>lambdaQuery()
                .in(BaseInternalSettlementEntity::getBaseId, allowed);
        if (filter.month() != null) {
            query.eq(BaseInternalSettlementEntity::getAttributionMonth, filter.month());
        }
        boolean includeUnsettled = isUnsettledStatusFilter(filter.status());
        for (BaseInternalSettlementEntity entity : settlementMapper.selectList(query)) {
            int lineCount = entity.getActiveLineCount() == null ? 0 : entity.getActiveLineCount();
            if (lineCount > 0 || includeUnsettled) {
                out.add(BaseOperatingLedgerMapping.internalSettleRow(entity));
            }
        }
    }

    private void collectPayrollSummaries(
            Set<Long> allowed, String month, Map<Long, String> baseNames, List<BaseOperatingLedgerRecordView> out) {
        YearMonth ym = month == null ? null : YearMonth.parse(month);
        Integer year = ym == null ? null : ym.getYear();
        Integer mon = ym == null ? null : ym.getMonthValue();
        BasePayrollLedgerAggView agg = payrollQuery.ledgerSummary(allowed, year, mon);
        for (SealedGroupSummary s : agg.sealedGroups()) {
            out.add(BaseOperatingLedgerMapping.payrollSealedRow(s, baseNames.getOrDefault(s.baseId(), OaConstants.EMPTY)));
        }
        for (PayBatchSummary b : agg.payBatches()) {
            out.add(BaseOperatingLedgerMapping.payrollPayBatchRow(b, baseNames.getOrDefault(b.baseId(), OaConstants.EMPTY)));
        }
    }

    private void collectExpenses(
            Set<Long> allowed, String month, Long categoryId, List<BaseOperatingLedgerRecordView> out) {
        LambdaQueryWrapper<BaseOperatingExpenseEntity> query = Wrappers.<BaseOperatingExpenseEntity>lambdaQuery()
                .in(BaseOperatingExpenseEntity::getBaseId, allowed);
        if (month != null) {
            query.eq(BaseOperatingExpenseEntity::getAttributionMonth, month);
        }
        if (categoryId != null) {
            query.eq(BaseOperatingExpenseEntity::getCategoryId, categoryId);
        }
        List<BaseOperatingExpenseEntity> rows = expenseMapper.selectList(query);
        Map<Long, PaymentAggRow> aggMap = expenseQueryService.aggregatePayments(rows);
        for (BaseOperatingExpenseEntity e : rows) {
            BaseExpenseRowView rowView = BaseOperatingExpenseMapping.rowView(e, aggMap.get(e.getId()));
            out.add(BaseOperatingLedgerMapping.expenseRow(rowView));
        }
    }

    private void collectAdjustments(
            Set<Long> allowed, String month, Long categoryId, List<BaseOperatingLedgerRecordView> out) {
        LambdaQueryWrapper<BaseOperatingAdjustmentEntity> query = Wrappers.<BaseOperatingAdjustmentEntity>lambdaQuery()
                .in(BaseOperatingAdjustmentEntity::getBaseId, allowed);
        if (month != null) {
            query.eq(BaseOperatingAdjustmentEntity::getAttributionMonth, month);
        }
        if (categoryId != null) {
            query.eq(BaseOperatingAdjustmentEntity::getCategoryId, categoryId);
        }
        for (BaseOperatingAdjustmentEntity entity : adjustmentMapper.selectList(query)) {
            out.add(BaseOperatingLedgerMapping.adjustmentRow(entity));
        }
    }

    private Map<Long, String> baseNameMap() {
        Map<Long, String> map = new LinkedHashMap<>();
        for (BaseRow row : baseRefMapper.allBases()) {
            map.put(row.id(), OaTexts.text(row.name()));
        }
        return map;
    }

    private static boolean matchesFilter(BaseOperatingLedgerRecordView row, LedgerFilter filter) {
        if (!filter.recordType().isEmpty() && !filter.recordType().equals(row.recordType())) {
            return false;
        }
        if (filter.categoryId() != null && !Objects.equals(filter.categoryId(), row.categoryId())) {
            return false;
        }
        if (!matchesDiff(row, filter.hasDiff())) {
            return false;
        }
        if (!matchesStatus(row, filter.status())) {
            return false;
        }
        return matchesKeyword(row, filter.kwLower());
    }

    private static boolean matchesDiff(BaseOperatingLedgerRecordView row, Boolean hasDiff) {
        if (hasDiff == null) {
            return true;
        }
        boolean isPayable = BaseOperatingConstants.LEDGER_TYPE_EXPENSE_PAYABLE.equals(row.recordType());
        if (Boolean.TRUE.equals(hasDiff)) {
            return isPayable
                    && !Boolean.TRUE.equals(row.voided())
                    && row.diffAmount() != null
                    && OaMoneyUtils.cents(row.diffAmount()).compareTo(BigDecimal.ZERO) != 0;
        }
        return !Boolean.TRUE.equals(row.voided())
                && (!isPayable || row.diffAmount() == null
                        || OaMoneyUtils.cents(row.diffAmount()).compareTo(BigDecimal.ZERO) == 0);
    }

    private static boolean matchesStatus(BaseOperatingLedgerRecordView row, String status) {
        boolean isVoided = Boolean.TRUE.equals(row.voided());
        if (status.isEmpty()) {
            return !isVoided;
        }
        if (BaseOperatingConstants.LEDGER_STATUS_VOIDED.equalsIgnoreCase(status)
                || BaseOperatingConstants.LEDGER_STATUS_VOIDED_TEXT.equals(status)) {
            return isVoided;
        }
        if (isVoided) {
            return false;
        }
        return status.equalsIgnoreCase(row.status()) || status.equals(row.statusText());
    }

    private static boolean isUnsettledStatusFilter(String status) {
        return BaseOperatingConstants.INTERNAL_SETTLE_STATUS_UNSETTLED.equalsIgnoreCase(status)
                || BaseOperatingConstants.INTERNAL_SETTLE_TEXT_UNSETTLED.equals(status);
    }

    private static boolean matchesKeyword(BaseOperatingLedgerRecordView row, String kwLower) {
        if (kwLower.isEmpty()) {
            return true;
        }
        return containsLower(row.baseName(), kwLower)
                || containsLower(row.code(), kwLower)
                || containsLower(row.title(), kwLower)
                || containsLower(row.categoryName(), kwLower)
                || containsLower(row.operatorName(), kwLower)
                || containsLower(row.projectCode(), kwLower)
                || containsLower(row.statusText(), kwLower);
    }

    private static boolean containsLower(String text, String needle) {
        return text != null && text.toLowerCase(Locale.ROOT).contains(needle);
    }

    private static Comparator<BaseOperatingLedgerRecordView> ledgerComparator() {
        return Comparator.comparing(BaseOperatingLedgerRecordView::attributionMonth, Comparator.reverseOrder())
                .thenComparing(BaseOperatingLedgerRecordView::occurredAt, Comparator.reverseOrder())
                .thenComparing(BaseOperatingLedgerRecordView::recordType)
                .thenComparing(BaseOperatingLedgerRecordView::sourceId, Comparator.reverseOrder());
    }
}
