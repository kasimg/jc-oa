package com.jc.oa.settle.service.support;

import static com.jc.oa.common.base.OaTexts.text;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.settle.SettleBillExportConstants;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 结算单导出 xlsx 写侧 (POI 原生造表, 照考勤月报多页工作簿 + 需求导出最简形先例):
 * 页1「明细」一申请一行 (同单多申请多行, 单信息列 0-8 纵向合并一格; 无申请单出一行空申请格),
 * 页2「汇总」供应商×付款月×打款公司 + 合计行, 页3「付款历史」一笔登记一行 (无登记不出行)。
 * 金额列数值格 (#,##0.00, 薪酬月度计薪 moneyCell 先例); 纯静态拆分件 (红线 16b 住 service/support/)。
 */
public final class SettleBillExportXlsxSupport {

    /** 明细行 (一申请一行; 前九列单信息同单重复, 后七列申请信息; 无申请单申请列为空) */
    public record DetailRow(String code, String supplier, String payer, String payMonth, String periods,
            String state, BigDecimal amount, BigDecimal paid, BigDecimal unpaid,
            String applyCode, String proj, String applyMonth, String way, String applyState,
            BigDecimal applyAmount, String initiator) {
    }

    /** 汇总行 (供应商×付款月×打款公司归并) */
    public record SummaryRow(String supplier, String payMonth, String payer, int count,
            BigDecimal amount, BigDecimal paid, BigDecimal unpaid) {
    }

    /** 付款历史行 (一笔登记一行; 前八列单信息同单重复) */
    public record PaymentRow(String code, String supplier, String payer, String payMonth, String state,
            BigDecimal amount, BigDecimal paid, BigDecimal unpaid,
            String payDate, BigDecimal payAmount, String operator, String note, String at) {
    }

    private SettleBillExportXlsxSupport() {
    }

    /** 三页工作簿 → xlsx 字节 (IO 失败折 SYS-500, 不吞) */
    public static byte[] build(List<DetailRow> details, List<SummaryRow> summary, List<PaymentRow> payments) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle head = headStyle(wb);
            CellStyle money = moneyStyle(wb);
            detailSheet(wb, head, money, details);
            summarySheet(wb, head, money, summary);
            paymentSheet(wb, head, money, payments);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw CommonErrorCode.SYSTEM_ERROR.of();
        }
    }

    private static void detailSheet(Workbook wb, CellStyle head, CellStyle money, List<DetailRow> rows) {
        Sheet sheet = wb.createSheet(SettleBillExportConstants.EXPORT_SHEET_DETAIL);
        sheet.setDefaultColumnWidth(14);
        headRow(sheet.createRow(0), SettleBillExportConstants.EXPORT_DETAIL_HEADERS, head);
        CellStyle billText = mergedStyle(wb, null);
        CellStyle billMoney = mergedStyle(wb, money);
        for (int i = 0; i < rows.size(); i++) {
            DetailRow d = rows.get(i);
            Row row = sheet.createRow(i + 1);
            // 单信息列 (0-8) 只写同单段首行, 续行留空待合并 (一单多申请 → 单信息合并一格展示)
            if (i == 0 || !rows.get(i - 1).code().equals(d.code())) {
                cellText(row, 0, d.code(), billText);
                cellText(row, 1, d.supplier(), billText);
                cellText(row, 2, d.payer(), billText);
                cellText(row, 3, d.payMonth(), billText);
                cellText(row, 4, d.periods(), billText);
                cellText(row, 5, d.state(), billText);
                number(row, 6, d.amount(), billMoney);
                number(row, 7, d.paid(), billMoney);
                number(row, 8, d.unpaid(), billMoney);
            }
            cellText(row, 9, d.applyCode());
            cellText(row, 10, d.proj());
            cellText(row, 11, d.applyMonth());
            cellText(row, 12, d.way());
            cellText(row, 13, d.applyState());
            if (d.applyAmount() == null) {
                cellText(row, 14, null);
            } else {
                number(row, 14, d.applyAmount(), money);
            }
            cellText(row, 15, d.initiator());
        }
        mergeBillCells(sheet, rows);
    }

    /** 同单连续段 (code 相同) 的单信息列 0-8 纵向合并; 单行段不合并 */
    private static void mergeBillCells(Sheet sheet, List<DetailRow> rows) {
        int start = 0;
        for (int i = 1; i <= rows.size(); i++) {
            if (i == rows.size() || !rows.get(i).code().equals(rows.get(start).code())) {
                if (i - start > 1) {
                    for (int c = 0; c <= 8; c++) {
                        sheet.addMergedRegion(new CellRangeAddress(start + 1, i, c, c));
                    }
                }
                start = i;
            }
        }
    }

    /** 合并格样式: 垂直居中 (金额格克隆 money 格式) */
    private static CellStyle mergedStyle(Workbook wb, CellStyle base) {
        CellStyle style = wb.createCellStyle();
        if (base != null) {
            style.cloneStyleFrom(base);
        }
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        return style;
    }

    private static void summarySheet(Workbook wb, CellStyle head, CellStyle money, List<SummaryRow> rows) {
        Sheet sheet = wb.createSheet(SettleBillExportConstants.EXPORT_SHEET_SUMMARY);
        sheet.setDefaultColumnWidth(16);
        headRow(sheet.createRow(0), SettleBillExportConstants.EXPORT_SUMMARY_HEADERS, head);
        int count = 0;
        BigDecimal amount = BigDecimal.ZERO;
        BigDecimal paid = BigDecimal.ZERO;
        BigDecimal unpaid = BigDecimal.ZERO;
        for (int i = 0; i < rows.size(); i++) {
            SummaryRow s = rows.get(i);
            Row row = sheet.createRow(i + 1);
            cellText(row, 0, s.supplier());
            cellText(row, 1, s.payMonth());
            cellText(row, 2, s.payer());
            row.createCell(3).setCellValue(s.count());
            number(row, 4, s.amount(), money);
            number(row, 5, s.paid(), money);
            number(row, 6, s.unpaid(), money);
            count += s.count();
            amount = amount.add(s.amount());
            paid = paid.add(s.paid());
            unpaid = unpaid.add(s.unpaid());
        }
        Row total = sheet.createRow(rows.size() + 1);
        cellText(total, 0, SettleBillExportConstants.EXPORT_TOTAL);
        total.createCell(3).setCellValue(count);
        number(total, 4, amount, money);
        number(total, 5, paid, money);
        number(total, 6, unpaid, money);
    }

    private static void paymentSheet(Workbook wb, CellStyle head, CellStyle money, List<PaymentRow> rows) {
        Sheet sheet = wb.createSheet(SettleBillExportConstants.EXPORT_SHEET_PAYMENT);
        sheet.setDefaultColumnWidth(14);
        sheet.setColumnWidth(11, 30 * 256);
        headRow(sheet.createRow(0), SettleBillExportConstants.EXPORT_PAYMENT_HEADERS, head);
        for (int i = 0; i < rows.size(); i++) {
            PaymentRow p = rows.get(i);
            Row row = sheet.createRow(i + 1);
            cellText(row, 0, p.code());
            cellText(row, 1, p.supplier());
            cellText(row, 2, p.payer());
            cellText(row, 3, p.payMonth());
            cellText(row, 4, p.state());
            number(row, 5, p.amount(), money);
            number(row, 6, p.paid(), money);
            number(row, 7, p.unpaid(), money);
            cellText(row, 8, p.payDate());
            number(row, 9, p.payAmount(), money);
            cellText(row, 10, p.operator());
            cellText(row, 11, p.note());
            cellText(row, 12, p.at());
        }
    }

    private static void headRow(Row row, String[] headers, CellStyle style) {
        for (int c = 0; c < headers.length; c++) {
            Cell cell = row.createCell(c);
            cell.setCellValue(headers[c]);
            cell.setCellStyle(style);
        }
    }

    private static void cellText(Row row, int col, String value) {
        row.createCell(col).setCellValue(text(value));
    }

    private static void cellText(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(text(value));
        cell.setCellStyle(style);
    }

    private static void number(Row row, int col, BigDecimal value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(OaMoneyUtils.excelNumber(value));
        cell.setCellStyle(style);
    }

    private static CellStyle headStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        Font font = wb.createFont();
        font.setBold(true);
        style.setFont(font);
        return style;
    }

    private static CellStyle moneyStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        style.setDataFormat(wb.createDataFormat().getFormat(SettleBillExportConstants.EXPORT_MONEY_FORMAT));
        return style;
    }
}