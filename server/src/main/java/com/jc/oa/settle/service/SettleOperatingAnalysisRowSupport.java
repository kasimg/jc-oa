package com.jc.oa.settle.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleErrorCode;
import com.jc.oa.settle.SettleOperatingConstants;
import com.jc.oa.settle.dto.OperatingAnalysisMetricsView;
import com.jc.oa.settle.dto.OperatingAnalysisRowView;
import com.jc.oa.settle.service.SettleOperatingAggregateSupport.ProjectFact;
import com.jc.oa.settle.service.SettleOperatingAnalysisGroupSupport.GroupRow;
import com.jc.oa.settle.service.SettleOperatingSource.Base;
import com.jc.oa.settle.service.SettleOperatingMetricsSupport.MetricsAcc;
import com.jc.oa.settle.service.SettleOperatingSupplierSupport.SupplierRow;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;

/** 多维经营分析行装配/排序/入参归一纯规则 (ticket 08). */
final class SettleOperatingAnalysisRowSupport {

    private SettleOperatingAnalysisRowSupport() {
    }

    static OperatingAnalysisRowView groupRow(Base base, String view, String dimension, GroupRow g,
            String month, String forecastScope, OperatingAnalysisMetricsView prev,
            OperatingAnalysisMetricsView year) {
        boolean projectDim = SettleOperatingConstants.DIM_PROJECT.equals(dimension);
        String proj = projectDim ? g.key() : "";
        String projectName = projectDim ? g.label() : "";
        String customer = SettleOperatingConstants.DIM_CUSTOMER.equals(dimension) ? g.key()
                : g.customer();
        String industry = SettleOperatingConstants.DIM_INDUSTRY.equals(dimension) ? g.key()
                : g.industry();
        String owner = SettleOperatingConstants.DIM_OWNER.equals(dimension) ? g.key() : g.owner();
        return new OperatingAnalysisRowView(view, dimension, g.key(), g.label(), 0, proj, projectName,
                customer, g.customerName(), g.customerShort(), industry, owner, g.owners(),
                g.pendingVerify(), g.needsVerify(), g.metadataSource(), month, base.period().type(),
                base.period().from(), base.period().to(), base.period().fullPeriod(), forecastScope,
                "", "", g.metrics(), prev, year);
    }

    static OperatingAnalysisRowView supplierRow(Base base, String view, SupplierRow sr,
            String month, String forecastScope, OperatingAnalysisMetricsView prev,
            OperatingAnalysisMetricsView year) {
        return new OperatingAnalysisRowView(view, SettleOperatingConstants.DIM_SUPPLIER, sr.sup(),
                OaTexts.hasText(sr.supplierName()) ? sr.supplierName() : sr.sup(), 0, "", "", "", "",
                "", "", "", List.of(), List.of(), false, "", month, base.period().type(),
                base.period().from(), base.period().to(), base.period().fullPeriod(), forecastScope,
                "", "", MetricsAcc.fromSupplier(sr).view(), prev, year);
    }

    static OperatingAnalysisRowView expenseRow(Base base, String view, String key, String label,
            BigDecimal amount, BigDecimal cash, BigDecimal prevAmount, BigDecimal prevCash,
            BigDecimal yearAmount, BigDecimal yearCash) {
        OperatingAnalysisMetricsView prev = prevAmount == null ? null
                : MetricsAcc.fromExpense(prevAmount, prevCash).view();
        OperatingAnalysisMetricsView year = yearAmount == null ? null
                : MetricsAcc.fromExpense(yearAmount, yearCash).view();
        return new OperatingAnalysisRowView(view, SettleOperatingConstants.DIM_EXPENSE, key, label, 0,
                "", "", "", "", "", "", "", List.of(), List.of(), false, "", "",
                base.period().type(), base.period().from(), base.period().to(),
                base.period().fullPeriod(), SettleOperatingConstants.FORECAST_SCOPE_FULL, "", "",
                MetricsAcc.fromExpense(amount, cash).view(), prev, year);
    }

    static OperatingAnalysisRowView internalBaseRow(Base base, String view, BigDecimal amount,
            BigDecimal prevAmount, BigDecimal yearAmount) {
        OperatingAnalysisMetricsView prev = prevAmount == null ? null
                : MetricsAcc.fromInternalBase(prevAmount).view();
        OperatingAnalysisMetricsView year = yearAmount == null ? null
                : MetricsAcc.fromInternalBase(yearAmount).view();
        return new OperatingAnalysisRowView(view, SettleOperatingConstants.DIM_EXPENSE,
                SettleOperatingConstants.EXPENSE_INTERNAL_BASE,
                SettleOperatingConstants.EXPENSE_INTERNAL_BASE_TEXT, 0,
                "", "", "", "", "", "", "", List.of(), List.of(), false, "", "",
                base.period().type(), base.period().from(), base.period().to(),
                base.period().fullPeriod(), SettleOperatingConstants.FORECAST_SCOPE_FULL, "", "",
                MetricsAcc.fromInternalBase(amount).view(), prev, year);
    }

    static OperatingAnalysisRowView abnormalRow(Base base, ProjectFact fact, String category) {
        SettleReconcileSupport.Metadata m = fact.meta();
        return new OperatingAnalysisRowView(SettleOperatingConstants.VIEW_ABNORMAL,
                SettleOperatingConstants.DIM_PROJECT, fact.proj() + ":" + category,
                fact.projectName() + "·" + SettleOperatingConstants.abnormalText(category), 0,
                fact.proj(), fact.projectName(), m.customer(), m.customerName(), m.customerShort(),
                m.industry(), m.owner(), m.owners(), m.pendingVerify(), m.needsVerify(),
                m.metadataSource(), "", base.period().type(), base.period().from(), base.period().to(),
                base.period().fullPeriod(), SettleOperatingConstants.FORECAST_SCOPE_FULL, category,
                SettleOperatingConstants.abnormalText(category), MetricsAcc.fromFact(fact, true).view(),
                null, null);
    }

    static List<OperatingAnalysisRowView> sortAndRank(List<OperatingAnalysisRowView> rows,
            String sort) {
        List<OperatingAnalysisRowView> sorted = new ArrayList<>(rows);
        if ("dimKey".equals(sort)) {
            sorted.sort(Comparator.comparing((OperatingAnalysisRowView r) -> OaTexts.text(r.dimKey()))
                    .thenComparing(r -> OaTexts.text(r.dimLabel())));
        } else {
            sorted.sort((a, b) -> compareMetric(a, b, sort));
        }
        List<OperatingAnalysisRowView> out = new ArrayList<>();
        int rank = 1;
        for (OperatingAnalysisRowView row : sorted) {
            out.add(withRank(row, rank++));
        }
        return out;
    }

    static OperatingAnalysisRowView withRank(OperatingAnalysisRowView r, int rank) {
        return new OperatingAnalysisRowView(r.view(), r.dimension(), r.dimKey(), r.dimLabel(), rank,
                r.proj(), r.projectName(), r.customer(), r.customerName(), r.customerShort(),
                r.industry(), r.owner(), r.owners(), r.pendingVerify(), r.needsVerify(),
                r.metadataSource(), r.month(), r.periodType(), r.from(), r.to(), r.fullPeriod(),
                r.forecastScope(), r.abnormalCategory(), r.abnormalCategoryText(), r.current(),
                r.previousPeriod(), r.yearAgo());
    }

    private static int compareMetric(OperatingAnalysisRowView a, OperatingAnalysisRowView b,
            String sort) {
        BigDecimal va = SettleOperatingMetricsSupport.metricValue(a.current(), sort);
        BigDecimal vb = SettleOperatingMetricsSupport.metricValue(b.current(), sort);
        if (va == null && vb != null) {
            return 1;
        }
        if (va != null && vb == null) {
            return -1;
        }
        int cmp = va == null ? 0 : vb.compareTo(va);
        return cmp != 0 ? cmp : OaTexts.text(a.dimKey()).compareTo(OaTexts.text(b.dimKey()));
    }

    static boolean isCostOrFunding(String view) {
        return SettleOperatingConstants.VIEW_FUNDING_GAP.equals(view)
                || SettleOperatingConstants.VIEW_COST_COMPOSITION.equals(view);
    }

    static String normalizeView(String raw) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            return SettleOperatingConstants.VIEW_PROJECT_PNL;
        }
        if (!SettleOperatingConstants.VIEWS.contains(value)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    static String normalizeDimension(String raw, String view) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            if (SettleOperatingConstants.VIEW_CUSTOMER_CONTRIBUTION.equals(view)) {
                return SettleOperatingConstants.DIM_CUSTOMER;
            }
            if (SettleOperatingConstants.VIEW_SUPPLIER_SPEND.equals(view)) {
                return SettleOperatingConstants.DIM_SUPPLIER;
            }
            return SettleOperatingConstants.DIM_PROJECT;
        }
        String lower = value.toLowerCase(Locale.ROOT);
        if (!SettleOperatingConstants.DIMENSIONS.contains(lower)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return lower;
    }

    static String normalizeSort(String raw, String view) {
        String value = OaTexts.trim(raw);
        if (value.isEmpty()) {
            return defaultSort(view);
        }
        if (!SettleOperatingMetricsSupport.allowedMetric(value)) {
            throw SettleErrorCode.FORM_INVALID.of();
        }
        return value;
    }

    private static String defaultSort(String view) {
        return switch (view) {
            case SettleOperatingConstants.VIEW_CUSTOMER_CONTRIBUTION -> "projectReceivable";
            case SettleOperatingConstants.VIEW_SUPPLIER_SPEND -> "supplierPaidCash";
            case SettleOperatingConstants.VIEW_FUNDING_GAP -> "projectUnsettled";
            case SettleOperatingConstants.VIEW_COST_COMPOSITION -> "supplierPayable";
            case SettleOperatingConstants.VIEW_TREND -> "projectReceivable";
            default -> "projectBalance";
        };
    }
}
