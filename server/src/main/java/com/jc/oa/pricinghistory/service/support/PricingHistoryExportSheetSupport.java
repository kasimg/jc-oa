package com.jc.oa.pricinghistory.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.pricinghistory.dto.PricingHistoryView;
import com.jc.oa.pricinghistory.mapping.PricingHistoryMapping;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Function;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 历史计价台账导出 xlsx 装配 (ticket 06): 与列表同筛选同范围同字段权限;
 * hiddenColumns 命中的列不入表头也不入数据 (承接单价/客户结算价/客户全称不落入受限角色导出件).
 */
public final class PricingHistoryExportSheetSupport {

    private static final String SHEET_NAME = "历史计价台账";
    private static final String YES = "是";
    private static final String NO = "否";

    private PricingHistoryExportSheetSupport() {
    }

    private record Col(String key, String title, Function<PricingHistoryView, Object> fn) {
    }

    public static byte[] build(List<PricingHistoryView> rows, List<String> hidden) {
        List<Col> cols = visibleCols(hidden);
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(SHEET_NAME);
            sheet.setDefaultColumnWidth(14);
            writeHeader(sheet, wb, cols);
            for (int i = 0; i < rows.size(); i++) {
                writeRow(sheet.createRow(i + 1), cols, rows.get(i));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw CommonErrorCode.SYSTEM_ERROR.of();
        }
    }

    private static List<Col> visibleCols(List<String> hidden) {
        List<Col> all = allCols();
        List<Col> out = new ArrayList<>();
        for (Col col : all) {
            if (hidden == null || !hidden.contains(col.key())) {
                out.add(col);
            }
        }
        return out;
    }

    private static List<Col> allCols() {
        List<Col> cols = new ArrayList<>();
        cols.addAll(basicCols());
        cols.addAll(customerCols());
        cols.addAll(executionCols());
        cols.addAll(changeCols());
        return cols;
    }

    private static List<Col> basicCols() {
        return List.of(
                col("bizDate", "业务时间", v -> v.bizDate()),
                col("sideText", "侧别", v -> v.sideText()),
                col("entryKindText", "记录类型", v -> v.entryKindText()),
                col("projectCode", "项目编号", v -> v.projectCode()),
                col("projectName", "项目名称", v -> v.projectName()),
                col("customerName", "客户", PricingHistoryView::customerName),
                col("supplierName", "供应商", v -> v.supplierName()),
                col("baseName", "基地", PricingHistoryView::baseName),
                col("counterpartyName", "交易方", v -> v.counterpartyName()),
                col("industry", "行业", v -> v.industry()),
                col("owner", "负责人", v -> v.owner()),
                col("pm", "项目经理", v -> v.pm()),
                col("stage", "环节", v -> v.stage()),
                col("dataType", "数据类型", v -> v.dataType()),
                col("unit", "计价单位", v -> v.unit()),
                col("queue", "队列", v -> v.queue()),
                col("conditions", "计价条件", v -> PricingHistoryMapping.conditionsText(v.conditions())),
                col("rawNote", "原始备注", v -> v.rawNote()));
    }

    private static List<Col> customerCols() {
        return List.of(
                col("arPrice", "客户侧单价", PricingHistoryView::arPrice),
                col("estQty", "客户预估量", PricingHistoryView::estQty),
                col("customerAmount", "客户侧金额", PricingHistoryView::customerAmount),
                col("period", "归属月", v -> v.period()),
                col("applicableFrom", "适用起", v -> v.applicableFrom()),
                col("applicableTo", "适用止", v -> v.applicableTo()));
    }

    private static List<Col> executionCols() {
        return List.of(
                col("execRefPrice", "执行参考价", PricingHistoryView::execRefPrice),
                col("execSettlePrice", "执行结算单价", PricingHistoryView::execSettlePrice),
                col("qty", "数量", PricingHistoryView::qty),
                col("coef", "系数", v -> v.coef() == null ? "" : String.valueOf(v.coef())),
                col("bonus", "奖惩", PricingHistoryView::bonus),
                col("finalAmount", "最终金额", PricingHistoryView::finalAmount),
                col("manualOverride", "人工覆盖", v -> v.manualOverride() ? YES : NO),
                col("priceBasis", "取价依据", PricingHistoryView::priceBasis));
    }

    private static List<Col> changeCols() {
        return List.of(
                col("priceField", "调价字段", v -> PricingHistoryTextsBridge.priceField(v.priceField())),
                col("priceBefore", "调价前", PricingHistoryView::priceBefore),
                col("priceAfter", "调价后", PricingHistoryView::priceAfter),
                col("effectiveAt", "生效时间", v -> v.effectiveAt()),
                col("operatorName", "操作人", v -> v.operatorName()),
                col("changeReason", "变更原因", v -> v.changeReason()),
                col("sourceDocKindText", "来源类型", v -> v.sourceDocKindText()),
                col("sourceDocCode", "来源单号", v -> v.sourceDocCode()),
                col("sourceLineRef", "来源行", v -> v.sourceLineRef()),
                col("missing", "缺失标记", v -> missingText(v.missing())));
    }

    private static Col col(String key, String title, Function<PricingHistoryView, Object> fn) {
        return new Col(key, title, fn);
    }

    private static String missingText(List<String> missing) {
        if (missing == null || missing.isEmpty()) {
            return "";
        }
        List<String> labels = new ArrayList<>();
        for (String code : missing) {
            labels.add(com.jc.oa.pricinghistory.PricingHistoryTexts.missing(code));
        }
        return String.join("、", labels);
    }

    private static void writeHeader(Sheet sheet, Workbook wb, List<Col> cols) {
        CellStyle head = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        head.setFont(font);
        Row header = sheet.createRow(0);
        for (int c = 0; c < cols.size(); c++) {
            Cell cell = header.createCell(c);
            cell.setCellValue(cols.get(c).title());
            cell.setCellStyle(head);
        }
    }

    private static void writeRow(Row row, List<Col> cols, PricingHistoryView view) {
        for (int c = 0; c < cols.size(); c++) {
            Cell cell = row.createCell(c);
            Object value = cols.get(c).fn().apply(view);
            cell.setCellValue(OaTexts.text(value));
        }
    }

    /** 调价字段文案桥 (避免直接在列定义里重复映射) */
    private static final class PricingHistoryTextsBridge {
        private PricingHistoryTextsBridge() {
        }

        static String priceField(String code) {
            return com.jc.oa.pricinghistory.PricingHistoryTexts.priceField(code);
        }
    }
}
