package com.jc.oa.settle.service.support;

import com.jc.oa.settle.dto.SettleBizSummaryView;
import com.jc.oa.settle.dto.SettleProjectSummaryView;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.List;

/** 客户结算汇总树累加结构与小计工具 (供 {@link SettleCustomerSummaryQueryService} 复用) */
public final class SettleCustomerSummarySupport {

    private SettleCustomerSummarySupport() {
    }

    public static final class StageAcc {
        public BigDecimal supplierAmount = BigDecimal.ZERO;
        public BigDecimal pendingAmount = BigDecimal.ZERO;
        public final List<SettleProjectSummaryView.SupLine> supplierLines = new ArrayList<>();
        public BigDecimal customerAmount = BigDecimal.ZERO;
        public final List<SettleBizSummaryView.CustomerLine> customerLines = new ArrayList<>();
    }

    public record StageRow(String stage, StageAcc acc) {
    }

    public record GroupRow(String id, String name, List<StageRow> stages) {
    }

    public record Tree(List<GroupRow> groups, boolean entered, BigDecimal customerTotal) {
    }

    public static BigDecimal supplierTotal(List<StageRow> rows) {
        BigDecimal total = BigDecimal.ZERO;
        for (StageRow row : rows) {
            total = total.add(row.acc().supplierAmount);
        }
        return total;
    }

    public static BigDecimal pendingTotal(List<StageRow> rows) {
        BigDecimal total = BigDecimal.ZERO;
        for (StageRow row : rows) {
            total = total.add(row.acc().pendingAmount);
        }
        return total;
    }

    public static BigDecimal customerTotal(List<StageRow> rows) {
        BigDecimal total = BigDecimal.ZERO;
        for (StageRow row : rows) {
            total = total.add(row.acc().customerAmount);
        }
        return total;
    }

    public static BigDecimal supplierTotalAll(Tree tree) {
        BigDecimal total = BigDecimal.ZERO;
        for (GroupRow row : tree.groups()) {
            total = total.add(supplierTotal(row.stages()));
        }
        return total;
    }

    public static BigDecimal pendingTotalAll(Tree tree) {
        BigDecimal total = BigDecimal.ZERO;
        for (GroupRow row : tree.groups()) {
            total = total.add(pendingTotal(row.stages()));
        }
        return total;
    }
}
