package com.jc.oa.settle.util;

import static com.jc.oa.common.base.OaConstants.DASH;
import static com.jc.oa.common.base.OaConstants.EMPTY;
import static com.jc.oa.common.base.OaTexts.nvl;
import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.settle.SettleConstants;
import com.jc.oa.settle.entity.SettleApplyEntity;
import com.jc.oa.settle.entity.SettleApplyLineEntity;
import com.jc.oa.settle.service.SettleLineStore;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFParagraph;
import org.apache.poi.xwpf.usermodel.XWPFRun;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.openxmlformats.schemas.wordprocessingml.x2006.main.CTRow;

/**
 * 结算单 Word 生成件 (V346): 行粒度 = 项目 × 执行计价明细 × 执行结算单价 × 系数
 * (同一明细同价同系数才合并; 不同明细即使显示文字相同也分行); 保留执行环节、数据类型、单位、队列、
 * 计价备注与数量/定价/金额; 跳过数量 ≤ 0 且无奖惩明细; 行金额 = Σ 已确认最终金额 (final_amount 优先)。
 */
public final class SettleBillDocUtils {

    private SettleBillDocUtils() {
    }

    /** 一张单据的一行 (模板十列: 序号/项目名称/执行环节/数据类型/计价单位/队列/计价备注/合格数据量/定价/结算金额) */
    public record DocRow(String seq, String proj, String stage, String type, String unit, String queue,
            String pricingRemark, String qty, String price, String amount) {
    }

    /**
     * 纸面行集合: 按申请 code 序 (调用方先排好) × 明细 id 序首次出现顺序; 一行都没有时占位一行
     * (项目/单位「—」, 金额 = 单据金额)。合并键 = 项目 × 执行计价明细 × 结算单价 × 系数
     * × 显示字段 (类型/单位/环节/队列/计价备注)。
     */
    public static List<DocRow> buildRows(List<SettleApplyEntity> applies,
            List<SettleApplyLineEntity> lines, BigDecimal billAmount, Map<Long, String> stages) {
        Map<Long, String> projOf = new LinkedHashMap<>();
        for (SettleApplyEntity a : applies) {
            projOf.put(a.getId(), text(a.getProjectName()));
        }
        Map<GroupKey, Acc> groups = new LinkedHashMap<>();
        for (SettleApplyLineEntity line : lines) {
            if (nvl(line.getQty()).signum() <= 0 && SettleLineStore.finalOf(line).signum() == 0) {
                continue;
            }
            Acc acc = new Acc(projOf.getOrDefault(line.getApplyId(), EMPTY), text(line.getDataType()),
                    text(line.getUnit()), stages.getOrDefault(line.getId(), EMPTY),
                    text(line.getQueue()), text(line.getPricingRemark()), line);
            groups.computeIfAbsent(acc.key(), k -> acc).add(line);
        }
        return finishRows(groups.values(), billAmount);
    }

    /** 行集合收尾: 金额求和 / 空单占位 / 差额「其他调整」行 */
    private static List<DocRow> finishRows(Collection<Acc> accs, BigDecimal billAmount) {
        List<DocRow> rows = new ArrayList<>();
        BigDecimal sum = BigDecimal.ZERO;
        for (Acc acc : accs) {
            rows.add(acc.row(rows.size() + 1));
            sum = sum.add(OaMoneyUtils.cents(acc.amount));
        }
        BigDecimal amount = OaMoneyUtils.cents(billAmount);
        if (rows.isEmpty()) {
            rows.add(new DocRow(String.valueOf(1), DASH, EMPTY, EMPTY, DASH, EMPTY, EMPTY, EMPTY, EMPTY,
                    money(amount)));
            return rows;
        }
        BigDecimal gap = amount.subtract(sum);
        if (gap.signum() != 0) {
            rows.add(new DocRow(String.valueOf(rows.size() + 1), SettleConstants.DOC_ADJUST, EMPTY, EMPTY,
                    EMPTY, EMPTY, EMPTY, EMPTY, EMPTY, money(gap)));
        }
        return rows;
    }

    /** 合并键 = 项目 × 执行计价明细 × 执行结算单价 × 系数 × 快照展示字段 (不同明细/快照不合并) */
    private record GroupKey(String proj, String detailId, String priceKey, String coefKey,
            String stage, String type, String unit, String queue, String pricingRemark) {
    }

    /** 行内累加器 */
    private static final class Acc {
        private final String proj;
        private final String type;
        private final String unit;
        private final String stage;
        private final String queue;
        private final String pricingRemark;
        private final BigDecimal price;
        private final String detailId;
        private final String coefKey;
        private BigDecimal qty = BigDecimal.ZERO;
        private BigDecimal amount = BigDecimal.ZERO;

        Acc(String proj, String type, String unit, String stage, String queue, String pricingRemark,
                SettleApplyLineEntity line) {
            this.proj = proj;
            this.type = type;
            this.unit = unit;
            this.stage = stage;
            this.queue = queue;
            this.pricingRemark = pricingRemark;
            this.price = line.getPrice();
            this.detailId = line.getCombinationRowId() == null
                    ? String.join("|", stage, type, unit, queue, pricingRemark)
                    : String.valueOf(line.getCombinationRowId());
            this.coefKey = String.valueOf(line.getCoef() == null ? 100 : line.getCoef());
        }

        GroupKey key() {
            String priceKey = price == null ? "∅" : price.stripTrailingZeros().toPlainString();
            return new GroupKey(proj, detailId, priceKey, coefKey, stage, type, unit, queue,
                    pricingRemark);
        }

        void add(SettleApplyLineEntity line) {
            qty = qty.add(nvl(line.getQty()));
            amount = amount.add(SettleLineStore.finalOf(line));
        }

        DocRow row(int seq) {
            return new DocRow(String.valueOf(seq), proj, stage, type, unit, queue, pricingRemark,
                    price == null ? EMPTY : plain(qty), price == null ? EMPTY : plain(price),
                    money(amount));
        }
    }

    /** 金额两位小数 (Q14; HALF_UP) */
    public static String money(BigDecimal value) {
        return OaMoneyUtils.moneyText(value);
    }

    /** 数量/定价去尾零 (Q14; 整数不带小数点) */
    public static String plain(BigDecimal value) {
        return nvl(value).stripTrailingZeros().toPlainString();
    }

    /** 填模板: values 为 {{键}} → 值; rows 按模板唯一数据行克隆填充, 保留行高/边框 */
    public static byte[] render(byte[] template, Map<String, String> values, List<DocRow> rows)
            throws IOException {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(template))) {
            XWPFTable table = doc.getTables().isEmpty() ? null : doc.getTables().get(0);
            int templateIndex = templateRowIndex(table);
            if (table != null && templateIndex >= 0) {
                XWPFTableRow source = table.getRow(templateIndex);
                for (int i = 0; i < rows.size(); i++) {
                    if (i == 0) {
                        fillRow(source, rows.get(i));
                    } else {
                        cloneRow(table, templateIndex + i, source, rows.get(i));
                    }
                }
            }
            replaceInParagraphs(doc.getParagraphs(), values);
            if (table != null) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        replaceInParagraphs(cell.getParagraphs(), values);
                    }
                }
            }
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            doc.write(out);
            return out.toByteArray();
        }
    }

    /** 数据行定位: 首列含 {{序号}} 的唯一行; 模板缺行 → -1 (调用方仍会填正文占位符) */
    private static int templateRowIndex(XWPFTable table) {
        if (table == null) {
            return -1;
        }
        String token = placeholder(SettleConstants.PH_SEQ);
        for (int i = 0; i < table.getRows().size(); i++) {
            XWPFTableCell first = table.getRow(i).getCell(0);
            if (first != null && first.getText().contains(token)) {
                return i;
            }
        }
        return -1;
    }

    /** 克隆数据行并在插入前填值: 先建复制行 (单元格缓存指向复制 XML), addRow 再整行拷回表格 */
    private static void cloneRow(XWPFTable table, int index, XWPFTableRow source, DocRow data) {
        CTRow copy = (CTRow) source.getCtRow().copy();
        XWPFTableRow row = new XWPFTableRow(copy, table);
        fillRow(row, data);
        table.addRow(row, index);
    }

    private static void fillRow(XWPFTableRow row, DocRow data) {
        List<XWPFTableCell> cells = row.getTableCells();
        String[] values = {data.seq(), data.proj(), data.stage(), data.type(), data.unit(), data.queue(),
            data.pricingRemark(), data.qty(), data.price(), data.amount()};
        for (int i = 0; i < cells.size() && i < values.length; i++) {
            setCellText(cells.get(i), values[i]);
        }
    }

    private static void setCellText(XWPFTableCell cell, String text) {
        if (cell.getParagraphs().isEmpty()) {
            cell.addParagraph();
        }
        setParagraphText(cell.getParagraphs().get(0), text);
    }

    private static void replaceInParagraphs(List<XWPFParagraph> paragraphs, Map<String, String> values) {
        for (XWPFParagraph p : paragraphs) {
            String merged = p.getText();
            if (!merged.contains(SettleConstants.PLACEHOLDER_OPEN)) {
                continue;
            }
            String replaced = merged;
            for (Map.Entry<String, String> entry : values.entrySet()) {
                replaced = replaced.replace(placeholder(entry.getKey()), entry.getValue());
            }
            setParagraphText(p, replaced);
        }
    }

    /** 合并 run 写法回首个 run (R8: 保留首个 run 字体/字号/颜色), 其余 run 清空 */
    private static void setParagraphText(XWPFParagraph p, String text) {
        List<XWPFRun> runs = p.getRuns();
        if (runs.isEmpty()) {
            if (!text.isEmpty()) {
                p.createRun().setText(text, 0);
            }
            return;
        }
        runs.get(0).setText(text, 0);
        for (int i = 1; i < runs.size(); i++) {
            runs.get(i).setText(EMPTY, 0);
        }
    }

    private static String placeholder(String key) {
        return String.format(SettleConstants.FMT_PLACEHOLDER, key);
    }
}
