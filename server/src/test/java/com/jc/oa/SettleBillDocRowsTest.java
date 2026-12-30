package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.util.SettleBillDocUtils;
import com.jc.oa.settle.util.SettleBillDocUtils.DocRow;
import java.io.ByteArrayInputStream;
import java.io.InputStream;
import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.junit.jupiter.api.Test;

/**
 * 结算单纸面行口径单测 (V346): 同一执行计价明细 + 同结算单价 + 同系数才合并;
 * 不同明细即使显示文字相同也分行; 数量 0 不入单; 差额「其他调整」/ 空单占位行。
 */
class SettleBillDocRowsTest {

    @Test
    void rendersEveryClonedRowWithItsOwnSnapshotValues() throws Exception {
        byte[] template;
        try (InputStream in = getClass().getClassLoader()
                .getResourceAsStream("templates/settle/settle-bill.docx")) {
            assertThat(in).isNotNull();
            template = in.readAllBytes();
        }
        List<DocRow> rows = List.of(
                new DocRow("1", "项目A", "标注", "类型A", "条", "Q1", "备注A", "10", "2", "20.00"),
                new DocRow("2", "项目A", "标注", "类型B", "张", "Q2", "备注B", "5", "3", "15.00"),
                new DocRow("3", "项目A", "标注", "类型C", "帧", "Q3", "备注C", "1", "4", "4.00"));
        byte[] out = SettleBillDocUtils.render(template, Map.of(), rows);
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(out))) {
            List<List<String>> data = doc.getTables().get(0).getRows().stream()
                    .map(r -> r.getTableCells().stream().map(XWPFTableCell::getText).toList())
                    .filter(cells -> cells.size() >= 10 && List.of("1", "2", "3").contains(cells.get(0)))
                    .toList();
            assertThat(data).hasSize(3);
            assertThat(data.get(0)).containsExactly(
                    "1", "项目A", "标注", "类型A", "条", "Q1", "备注A", "10", "2", "20.00");
            assertThat(data.get(1)).containsExactly(
                    "2", "项目A", "标注", "类型B", "张", "Q2", "备注B", "5", "3", "15.00");
            assertThat(data.get(2)).containsExactly(
                    "3", "项目A", "标注", "类型C", "帧", "Q3", "备注C", "1", "4", "4.00");
        }
    }

    @Test
    void mergesSameDetailSamePriceSameCoefAndPrintsQtyPrice() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A"), apply(2L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "含返工"),
                        line(2L, 101L, "默认", "条", "5", "2", "10", "0", 12L, "标注", "Q-01", "含返工")),
                new BigDecimal("30"), Map.of(11L, "标注", 12L, "标注"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "标注", "默认", "条", "Q-01", "含返工", "15", "2", "30.00"));
    }

    @Test
    void splitsRowsByDetailIdEvenWhenDisplayTextSame() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "备注A"),
                        line(1L, 102L, "默认", "条", "10", "2", "20", "0", 12L, "标注", "Q-01", "备注A")),
                new BigDecimal("40"), Map.of(11L, "标注", 12L, "标注"));
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0).amount()).isEqualTo("20.00");
        assertThat(rows.get(1).amount()).isEqualTo("20.00");
    }

    @Test
    void splitsSameDetailSamePriceSameCoefWhenSnapshotFieldsDiffer() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "备注A"),
                        line(1L, 101L, "默认", "条", "10", "2", "20", "0", 12L, "质检", "Q-01", "备注A"),
                        line(1L, 101L, "默认", "条", "10", "2", "20", "0", 13L, "标注", "Q-02", "备注A"),
                        line(1L, 101L, "默认", "条", "10", "2", "20", "0", 14L, "标注", "Q-01", "备注B"),
                        line(1L, 101L, "文本情感", "张", "10", "2", "20", "0", 15L, "标注", "Q-01", "备注A")),
                new BigDecimal("100"),
                Map.of(11L, "标注", 12L, "质检", 13L, "标注", 14L, "标注", 15L, "标注"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "标注", "默认", "条", "Q-01", "备注A", "10", "2", "20.00"),
                new DocRow("2", "项目A", "质检", "默认", "条", "Q-01", "备注A", "10", "2", "20.00"),
                new DocRow("3", "项目A", "标注", "默认", "条", "Q-02", "备注A", "10", "2", "20.00"),
                new DocRow("4", "项目A", "标注", "默认", "条", "Q-01", "备注B", "10", "2", "20.00"),
                new DocRow("5", "项目A", "标注", "文本情感", "张", "Q-01", "备注A", "10", "2", "20.00"));
    }

    @Test
    void splitsRowsByPriceAndCoefAndDisplayFields() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "备注A"),
                        line(1L, 102L, "默认", "条", "10", "3", "30", "0", 12L, "标注", "Q-01", "备注A"),
                        line(1L, 103L, "默认", "条", "10", "2", "18", "0", 13L, "标注", "Q-01", "备注A"),
                        line(1L, 104L, "默认", "条", "10", "2", "20", "0", 14L, "质检", "Q-01", "备注A"),
                        line(1L, 105L, "文本情感", "条", "10", "2", "20", "0", 15L, "标注", "Q-01", "备注A")),
                new BigDecimal("108"), Map.of(11L, "标注", 12L, "标注", 13L, "标注", 14L, "质检", 15L, "标注"));
        assertThat(rows).hasSize(5);
    }

    @Test
    void coefAndBonusKeepAmountConsistentWithQtyPricePrinted() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(lineCoef(1L, 101L, "默认", "条", "80", "2", "160", "6", 90, 11L, "采集", "Q-01", "备注")),
                new BigDecimal("150"), Map.of(11L, "采集"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "采集", "默认", "条", "Q-01", "备注", "80", "2", "150.00"));
    }

    @Test
    void confirmedFinalAmountWinsOverRuleRecalculation() {
        SettleApplyLineEntity line = lineCoef(1L, 101L, "默认", "条", "1", "1.0050", "1.0050", "0",
                50, 11L, "标注", "Q-01", "");
        line.setFinalAmount(new BigDecimal("0.50"));
        List<DocRow> rows = SettleBillDocUtils.buildRows(List.of(apply(1L, "项目A")), List.of(line),
                new BigDecimal("0.50"), Map.of(11L, "标注"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "标注", "默认", "条", "Q-01", "", "1", "1.005", "0.50"));
    }

    @Test
    void keepsZeroQtyBonusLineAndSkipsZeroBonusLine() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", ""),
                        line(1L, 102L, "默认", "条", "0", "5", "0", "500", 12L, "标注", "Q-01", ""),
                        line(1L, 103L, "默认", "条", "0", "5", "0", "0", 13L, "标注", "Q-01", "")),
                new BigDecimal("520"), Map.of(11L, "标注", 12L, "标注", 13L, "标注"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "标注", "默认", "条", "Q-01", "", "10", "2", "20.00"),
                new DocRow("2", "项目A", "标注", "默认", "条", "Q-01", "", "0", "5", "500.00"));
    }

    @Test
    void printsOneCentGapAsAdjustmentWithZeroTolerance() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "")),
                new BigDecimal("20.01"), Map.of(11L, "标注"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "标注", "默认", "条", "Q-01", "", "10", "2", "20.00"),
                new DocRow("2", "其他调整", "", "", "", "", "", "", "", "0.01"));
    }

    @Test
    void adjustmentUsesPerRowPrintedCentsAndSkipsZeroGap() {
        SettleApplyLineEntity first = line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "");
        first.setFinalAmount(new BigDecimal("10.004"));
        SettleApplyLineEntity second = line(1L, 102L, "默认", "条", "10", "2", "20", "0", 12L, "标注", "Q-01", "");
        second.setFinalAmount(new BigDecimal("10.004"));
        List<DocRow> rows = SettleBillDocUtils.buildRows(List.of(apply(1L, "项目A")),
                List.of(first, second), new BigDecimal("20.008"), Map.of(11L, "标注", 12L, "标注"));
        assertThat(rows).hasSize(3);
        assertThat(rows.get(2)).isEqualTo(
                new DocRow("3", "其他调整", "", "", "", "", "", "", "", "0.01"));

        SettleApplyLineEntity a = line(1L, 101L, "默认", "条", "10", "2", "20", "0", 11L, "标注", "Q-01", "");
        a.setFinalAmount(new BigDecimal("10.001"));
        SettleApplyLineEntity b = line(1L, 102L, "默认", "条", "10", "2", "20", "0", 12L, "标注", "Q-01", "");
        b.setFinalAmount(new BigDecimal("10.001"));
        List<DocRow> zeroGap = SettleBillDocUtils.buildRows(List.of(apply(1L, "项目A")),
                List.of(a, b), new BigDecimal("20.004"), Map.of(11L, "标注", 12L, "标注"));
        assertThat(zeroGap).hasSize(2);
        assertThat(zeroGap).noneMatch(r -> "其他调整".equals(r.proj()));
    }

    @Test
    void unpricedLineLeavesQtyPriceBlank() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(
                List.of(apply(1L, "项目A")),
                List.of(line(1L, 101L, "默认", "条", "10", null, "0", "0", 11L, "标注", "Q-01", "")),
                new BigDecimal("0"), Map.of(11L, "标注"));
        assertThat(rows).containsExactly(
                new DocRow("1", "项目A", "标注", "默认", "条", "Q-01", "", "", "", "0.00"));
    }

    @Test
    void emptyBillGetsPlaceholderRowWithBillAmount() {
        List<DocRow> rows = SettleBillDocUtils.buildRows(List.of(), List.of(),
                new BigDecimal("106000"), Map.of());
        assertThat(rows).containsExactly(
                new DocRow("1", "—", "", "", "—", "", "", "", "", "106000.00"));
    }

    private static SettleApplyEntity apply(Long id, String projectName) {
        SettleApplyEntity row = new SettleApplyEntity();
        row.setId(id);
        row.setProjectName(projectName);
        return row;
    }

    private static SettleApplyLineEntity line(Long applyId, Long comboId, String type, String unit,
            String qty, String price, String amount, String bonus, Long lineId, String stage,
            String queue, String pricingRemark) {
        return lineCoef(applyId, comboId, type, unit, qty, price, amount, bonus, 100, lineId, stage,
                queue, pricingRemark);
    }

    private static SettleApplyLineEntity lineCoef(Long applyId, Long comboId, String type, String unit,
            String qty, String price, String amount, String bonus, int coef, Long lineId,
            String stage, String queue, String pricingRemark) {
        SettleApplyLineEntity row = new SettleApplyLineEntity();
        row.setId(lineId);
        row.setApplyId(applyId);
        row.setCombinationRowId(comboId);
        row.setDataType(type);
        row.setUnit(unit);
        row.setQty(new BigDecimal(qty));
        row.setPrice(price == null ? null : new BigDecimal(price));
        row.setAmount(new BigDecimal(amount));
        row.setBonus(new BigDecimal(bonus));
        row.setCoef(coef);
        row.setQueue(queue);
        row.setPricingRemark(pricingRemark);
        return row;
    }
}
