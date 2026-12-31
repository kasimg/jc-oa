package com.jc.oa.settle.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.dto.SettleBizSummaryView;
import com.jc.oa.settle.dto.SettleProjectSummaryView;
import com.jc.oa.settle.entity.SettleCustomerLineEntity;
import com.jc.oa.settle.mapper.SettleProjectRefMapper;
import com.jc.oa.settle.mapping.SettleCustomerMapping;
import com.jc.oa.settle.mapping.SettleMapping;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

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

    public record StageRow(String stage, StageAcc acc, String sourceId, String sourceLabel,
            String pmSourceLabel) {

        public StageRow(String stage, StageAcc acc) {
            this(stage, acc, "", "", "");
        }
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

    public static String firstStage(String csId, Map<Long, SettleProjectRefMapper.CustStageRef> dict) {
        Long cid = OaTexts.longOr(OaTexts.trim(csId), null);
        SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
        List<String> stages = row == null ? List.of() : SettleCustomerMapping.stages(row);
        return stages.isEmpty() ? "" : stages.get(0);
    }

    public static List<GroupRow> classifyLegacy(List<String> csIds,
            Map<Long, SettleProjectRefMapper.CustStageRef> dict, Map<String, String> stageToCs,
            Map<String, StageAcc> acc) {
        List<GroupRow> out = new ArrayList<>();
        for (String csId : csIds) {
            Long cid = OaTexts.longOr(csId, null);
            SettleProjectRefMapper.CustStageRef row = cid == null ? null : dict.get(cid);
            if (row == null) {
                continue;
            }
            List<StageRow> stages = stagesOf(csId, row, stageToCs, acc);
            if (!stages.isEmpty()) {
                out.add(new GroupRow(csId, OaTexts.text(row.name()), stages));
            }
        }
        List<StageRow> loose = looseStages(stageToCs, acc);
        if (!loose.isEmpty()) {
            out.add(new GroupRow("", SettleConstants.UNCLASSIFIED, loose));
        }
        return out;
    }

    private static List<StageRow> stagesOf(String csId, SettleProjectRefMapper.CustStageRef row,
            Map<String, String> stageToCs, Map<String, StageAcc> acc) {
        List<StageRow> stages = new ArrayList<>();
        Set<String> added = new HashSet<>();
        for (String stage : SettleCustomerMapping.stages(row)) {
            StageAcc sa = acc.get(stage);
            if (sa != null && csId.equals(stageToCs.get(stage)) && added.add(stage)) {
                stages.add(new StageRow(stage, sa));
            }
        }
        for (Map.Entry<String, StageAcc> entry : acc.entrySet()) {
            if (csId.equals(stageToCs.get(entry.getKey())) && added.add(entry.getKey())) {
                stages.add(new StageRow(entry.getKey(), entry.getValue()));
            }
        }
        return stages;
    }

    private static List<StageRow> looseStages(Map<String, String> stageToCs, Map<String, StageAcc> acc) {
        List<StageRow> loose = new ArrayList<>();
        for (Map.Entry<String, StageAcc> entry : acc.entrySet()) {
            if (!stageToCs.containsKey(entry.getKey())) {
                loose.add(new StageRow(entry.getKey(), entry.getValue()));
            }
        }
        return loose;
    }

    public static void appendCustomerLine(StageAcc sa, SettleCustomerLineEntity line) {
        BigDecimal amount = SettleCustomerMapping.finalAmount(line);
        sa.customerAmount = sa.customerAmount.add(amount);
        Object ar = line.getArPrice() == null ? "" : SettleMapping.decOut(line.getArPrice());
        sa.customerLines.add(new SettleBizSummaryView.CustomerLine(
                OaTexts.text(line.getDataType()), OaTexts.text(line.getUnit()),
                SettleMapping.decOut(line.getQty()), ar, SettleMapping.moneyOut(amount),
                OaTexts.text(line.getRemark())));
    }

    public static List<SettleProjectSummaryView.Stage> pmStages(List<StageRow> rows) {
        List<SettleProjectSummaryView.Stage> out = new ArrayList<>();
        for (StageRow row : rows) {
            out.add(new SettleProjectSummaryView.Stage(row.stage(),
                    SettleMapping.moneyOut(row.acc().supplierAmount), row.acc().supplierLines,
                    SettleMapping.moneyOut(row.acc().pendingAmount), row.sourceId(), row.pmSourceLabel()));
        }
        return out;
    }

    public static SettleBizSummaryView.Group bizGroup(GroupRow row, boolean entered) {
        List<SettleBizSummaryView.Stage> stages = new ArrayList<>();
        for (StageRow stage : row.stages()) {
            stages.add(bizStage(stage, entered));
        }
        BigDecimal supplier = supplierTotal(row.stages());
        BigDecimal customer = entered ? customerTotal(row.stages()) : null;
        return new SettleBizSummaryView.Group(row.id(), row.name(), SettleMapping.moneyOut(supplier),
                entered ? SettleMapping.moneyOut(customer) : null,
                entered ? SettleMapping.moneyOut(SettleCustomerMapping.diff(customer, supplier)) : null,
                stages, SettleMapping.moneyOut(pendingTotal(row.stages())));
    }

    private static SettleBizSummaryView.Stage bizStage(StageRow row, boolean entered) {
        StageAcc acc = row.acc();
        BigDecimal customer = entered ? acc.customerAmount : null;
        return new SettleBizSummaryView.Stage(row.stage(),
                SettleMapping.moneyOut(acc.supplierAmount),
                entered ? SettleMapping.moneyOut(customer) : null,
                entered ? SettleMapping.moneyOut(SettleCustomerMapping.diff(customer, acc.supplierAmount)) : null,
                acc.supplierLines, entered ? acc.customerLines : List.of(),
                SettleMapping.moneyOut(acc.pendingAmount), row.sourceId(), row.sourceLabel());
    }
}
