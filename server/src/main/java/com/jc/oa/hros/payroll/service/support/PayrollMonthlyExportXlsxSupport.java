package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollMonthlyExportConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.HexFormat;
import java.util.List;
import org.apache.poi.ss.usermodel.BorderStyle;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.FillPatternType;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.VerticalAlignment;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFCellStyle;
import org.apache.poi.xssf.usermodel.XSSFColor;
import org.apache.poi.xssf.usermodel.XSSFFont;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 月度计薪单 xlsx 装配 (对齐「嘉创7月份工资表」模板 26 列; POI 原生造表, 复用 easyexcel 内嵌 poi):
 * 行0 标题合并整行, 行1 组头 + 行2 列名 (A/B/C 与无组头金额列纵向合并两行), 数据行3起;
 * A/B/C = 姓名/系统登录名/月报实出勤, D 起逐列金额 (0.00 数字格式, 细边框)。
 * 纯静态拆分件 (红线 16b 住 service/support/); 取数/列计划由 PayrollMonthlyExportService 装好传入。
 */
public final class PayrollMonthlyExportXlsxSupport {

    /** 导出列定义: header 列名, group 两级表头组头 (null = 无组头纵向合并), width 列宽字符, fillHex 表头底色 */
    public record Column(String header, String group, int width, String fillHex) {
    }

    /** 导出一行: A 姓名 / B 账号 / C 考勤天数 (小数去尾零) / amounts 与 Column 一一对应 (D 起逐列金额) */
    public record Row(String name, String account, BigDecimal attendDays, List<BigDecimal> amounts) {
    }

    /** 固定列定义: header 列名 / group 组头 / width 列宽 / candidates 项目名候选 / fillHex 表头底色 */
    public record FixedColumn(String header, String group, int width, List<String> candidates,
            String fillHex) {
    }

    /** 26 列模板 D~Z 固定金额列 (R/X/Z 计算列无候选; 追加列由导出服务插入) */
    public static final List<FixedColumn> FIXED_COLUMNS = List.of(
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_BASE, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_BASE),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_POSITION, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 15, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_POSITION),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_HOUSE, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 8, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_HOUSE),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_FULL_ATTEND, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 11,
                    PayrollMonthlyExportConstants.EXPORT_FILL_FULL_ATTEND, PayrollMonthlyExportConstants.EXPORT_HEAD_FULL_ATTEND),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_SENIORITY, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 10, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_SENIORITY),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_PROJECT_BONUS, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 15, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_PROJECT_BONUS),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_PERF, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_PERF),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_PERF_BONUS, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_PERF_BONUS),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_OVERTIME, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 10, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_OVERTIME),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_PART_TIME, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 10, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_PART_TIME),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_TEAM_BONUS, PayrollMonthlyExportConstants.EXPORT_GROUP_INCOME, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_ITEM_TEAM_PLANNING, PayrollMonthlyExportConstants.EXPORT_ITEM_PROJECT_REWARD,
                    PayrollMonthlyExportConstants.EXPORT_ITEM_CERT_BONUS, PayrollMonthlyExportConstants.EXPORT_HEAD_TEAM_BONUS),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_PERSONAL_LEAVE, PayrollMonthlyExportConstants.EXPORT_GROUP_OTHER, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_PERSONAL_LEAVE),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_SICK_LEAVE, PayrollMonthlyExportConstants.EXPORT_GROUP_OTHER, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_SICK_LEAVE),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_DAILY_DEDUCT, PayrollMonthlyExportConstants.EXPORT_GROUP_OTHER, 12, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_DAILY_DEDUCT, PayrollMonthlyExportConstants.EXPORT_ITEM_DAILY_REPORT,
                    PayrollMonthlyExportConstants.EXPORT_ITEM_FULL_ATTEND_DEDUCT,
                    PayrollMonthlyExportConstants.EXPORT_ITEM_LATE_EARLY_LEGACY),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_GROSS, null, 13, null),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_PENSION, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 10,
                    PayrollMonthlyExportConstants.EXPORT_FILL_INSURANCE, PayrollMonthlyExportConstants.EXPORT_HEAD_PENSION),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_MEDICAL, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 10,
                    PayrollMonthlyExportConstants.EXPORT_FILL_INSURANCE, PayrollMonthlyExportConstants.EXPORT_HEAD_MEDICAL),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_UNEMPLOYMENT, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 10,
                    PayrollMonthlyExportConstants.EXPORT_FILL_INSURANCE, PayrollMonthlyExportConstants.EXPORT_HEAD_UNEMPLOYMENT),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_MAJOR_MEDICAL, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 14,
                    PayrollMonthlyExportConstants.EXPORT_FILL_INSURANCE, PayrollMonthlyExportConstants.EXPORT_HEAD_MAJOR_MEDICAL,
                    PayrollMonthlyExportConstants.EXPORT_ITEM_SUPPLEMENT_MEDICAL),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_FUND, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 15,
                    PayrollMonthlyExportConstants.EXPORT_FILL_INSURANCE, PayrollMonthlyExportConstants.EXPORT_HEAD_FUND),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_INSURANCE, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 12, null),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_TAX, PayrollMonthlyExportConstants.EXPORT_GROUP_DEDUCTION, 21, null,
                    PayrollMonthlyExportConstants.EXPORT_HEAD_TAX),
            fixed(PayrollMonthlyExportConstants.EXPORT_HEAD_NET, null, 13, null));

    private static FixedColumn fixed(String header, String group, int width, String fillHex,
            String... candidates) {
        return new FixedColumn(header, group, width, List.of(candidates), fillHex);
    }

    private static final int COL_NAME = 0;
    private static final int COL_ACCOUNT = 1;
    private static final int COL_ATTEND = 2;
    private static final int FIRST_MONEY_COL = 3;
    private static final int TITLE_ROW = 0;
    private static final int GROUP_ROW = 1;
    private static final int HEAD_ROW = 2;
    private static final int FIRST_DATA_ROW = 3;
    private static final int WIDTH_NAME = 9;
    private static final int WIDTH_ACCOUNT = 23;
    private static final int WIDTH_ATTEND = 12;
    private static final int WIDTH_UNIT = 256;
    private static final short TITLE_FONT_SIZE = 16;
    private static final short HEAD_FONT_SIZE = 11;

    private PayrollMonthlyExportXlsxSupport() {
    }

    /** 标题 + 两级表头 + 数据行 → xlsx 字节 (IO 失败折导出失败码, 不吞) */
    public static byte[] build(String title, List<Column> columns, List<Row> rows) {
        try (XSSFWorkbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(PayrollMonthlyExportConstants.EXPORT_SHEET_NAME);
            XSSFFont titleFont = font(wb, true, TITLE_FONT_SIZE);
            XSSFFont headFont = font(wb, true, HEAD_FONT_SIZE);
            XSSFFont dataFont = font(wb, false, HEAD_FONT_SIZE);
            int lastCol = FIRST_MONEY_COL + columns.size() - 1;
            titleRow(sheet, wb, titleFont, title, lastCol);
            headerRows(sheet, wb, headFont, columns);
            CellStyle textStyle = centerStyle(wb, dataFont);
            CellStyle moneyStyle = moneyStyle(wb, dataFont);
            for (int i = 0; i < rows.size(); i++) {
                dataRow(sheet, FIRST_DATA_ROW + i, rows.get(i), textStyle, moneyStyle);
            }
            widths(sheet, columns);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw PayrollErrorCode.EXPORT_FAILED.of();
        }
    }

    /** 标题行整行合并 (粗体 16 居中) */
    private static void titleRow(Sheet sheet, XSSFWorkbook wb, XSSFFont font, String title, int lastCol) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        var row = sheet.createRow(TITLE_ROW);
        row.setHeight((short) PayrollMonthlyExportConstants.EXPORT_ROW_HEIGHT_TITLE_TWIPS);
        var cell = row.createCell(COL_NAME);
        cell.setCellValue(title);
        cell.setCellStyle(style);
        sheet.addMergedRegion(new CellRangeAddress(TITLE_ROW, TITLE_ROW, COL_NAME, lastCol));
    }

    /** 两级表头: A/B/C 与无组头金额列纵向合并行1-2; 同组相邻列行1 横向合并 (仅起始格写组名) */
    private static void headerRows(Sheet sheet, XSSFWorkbook wb, XSSFFont font, List<Column> columns) {
        sheet.createRow(GROUP_ROW);
        sheet.createRow(HEAD_ROW)
                .setHeight((short) PayrollMonthlyExportConstants.EXPORT_ROW_HEIGHT_HEAD_TWIPS);
        fixedHeader(sheet, wb, font);
        int moneyIdx = 0;
        while (moneyIdx < columns.size()) {
            Column column = columns.get(moneyIdx);
            if (column.group() == null) {
                headerCell(sheet, GROUP_ROW, FIRST_MONEY_COL + moneyIdx, column.header(),
                        headStyle(wb, font, column.fillHex()));
                headerCell(sheet, HEAD_ROW, FIRST_MONEY_COL + moneyIdx, OaConstants.EMPTY,
                        headStyle(wb, font, column.fillHex()));
                sheet.addMergedRegion(new CellRangeAddress(GROUP_ROW, HEAD_ROW,
                        FIRST_MONEY_COL + moneyIdx, FIRST_MONEY_COL + moneyIdx));
                moneyIdx++;
            } else {
                moneyIdx = groupRun(sheet, wb, font, columns, moneyIdx);
            }
        }
    }

    /** 一组相邻同组头列: 行1 合并只写组名, 行2 逐列写列名; 返回下一列下标 */
    private static int groupRun(Sheet sheet, XSSFWorkbook wb, XSSFFont font, List<Column> columns, int start) {
        String group = columns.get(start).group();
        int end = start;
        while (end + 1 < columns.size() && group.equals(columns.get(end + 1).group())) {
            end++;
        }
        for (int i = start; i <= end; i++) {
            Column column = columns.get(i);
            headerCell(sheet, GROUP_ROW, FIRST_MONEY_COL + i,
                    i == start ? group : OaConstants.EMPTY, headStyle(wb, font, column.fillHex()));
            headerCell(sheet, HEAD_ROW, FIRST_MONEY_COL + i, column.header(),
                    headStyle(wb, font, column.fillHex()));
        }
        sheet.addMergedRegion(new CellRangeAddress(GROUP_ROW, GROUP_ROW,
                FIRST_MONEY_COL + start, FIRST_MONEY_COL + end));
        return end + 1;
    }

    /** A/B/C 表头: 行1-2 纵向合并, 列名写合并区首格 (模板事实: A5/A6 区文本在 A5) */
    private static void fixedHeader(Sheet sheet, XSSFWorkbook wb, XSSFFont font) {
        headerCell(sheet, GROUP_ROW, COL_NAME, PayrollMonthlyExportConstants.EXPORT_HEAD_NAME, headStyle(wb, font, null));
        headerCell(sheet, GROUP_ROW, COL_ACCOUNT, PayrollMonthlyExportConstants.EXPORT_HEAD_ACCOUNT, headStyle(wb, font, null));
        headerCell(sheet, GROUP_ROW, COL_ATTEND, PayrollMonthlyExportConstants.EXPORT_HEAD_ATTEND, headStyle(wb, font, null));
        headerCell(sheet, HEAD_ROW, COL_NAME, OaConstants.EMPTY, headStyle(wb, font, null));
        headerCell(sheet, HEAD_ROW, COL_ACCOUNT, OaConstants.EMPTY, headStyle(wb, font, null));
        headerCell(sheet, HEAD_ROW, COL_ATTEND, OaConstants.EMPTY, headStyle(wb, font, null));
        sheet.addMergedRegion(new CellRangeAddress(GROUP_ROW, HEAD_ROW, COL_NAME, COL_NAME));
        sheet.addMergedRegion(new CellRangeAddress(GROUP_ROW, HEAD_ROW, COL_ACCOUNT, COL_ACCOUNT));
        sheet.addMergedRegion(new CellRangeAddress(GROUP_ROW, HEAD_ROW, COL_ATTEND, COL_ATTEND));
    }

    /** 一行数据: A/B/C 文本 + D 起金额 (空值 0.00) */
    private static void dataRow(Sheet sheet, int rowIndex, Row data, CellStyle textStyle, CellStyle moneyStyle) {
        textCell(sheet, rowIndex, COL_NAME, data.name(), textStyle);
        textCell(sheet, rowIndex, COL_ACCOUNT, data.account(), textStyle);
        textCell(sheet, rowIndex, COL_ATTEND, data.attendDays() == null
                ? OaConstants.EMPTY : attendText(data.attendDays()), textStyle);
        for (int i = 0; i < data.amounts().size(); i++) {
            moneyCell(sheet, rowIndex, FIRST_MONEY_COL + i, data.amounts().get(i), moneyStyle);
        }
    }

    /** 实出勤天数文本 (去尾零: 20.000 → 20, 22.500 → 22.5) */
    private static String attendText(BigDecimal value) {
        return value.stripTrailingZeros().toPlainString();
    }

    /** 列宽 (字符宽 × 256) */
    private static void widths(Sheet sheet, List<Column> columns) {
        sheet.setColumnWidth(COL_NAME, WIDTH_NAME * WIDTH_UNIT);
        sheet.setColumnWidth(COL_ACCOUNT, WIDTH_ACCOUNT * WIDTH_UNIT);
        sheet.setColumnWidth(COL_ATTEND, WIDTH_ATTEND * WIDTH_UNIT);
        for (int i = 0; i < columns.size(); i++) {
            sheet.setColumnWidth(FIRST_MONEY_COL + i, columns.get(i).width() * WIDTH_UNIT);
        }
    }

    private static void headerCell(Sheet sheet, int rowIndex, int col, String value, XSSFCellStyle style) {
        cell(sheet, rowIndex, col, value, null, style);
    }

    private static void textCell(Sheet sheet, int rowIndex, int col, String value, CellStyle style) {
        cell(sheet, rowIndex, col, value, null, style);
    }

    private static void moneyCell(Sheet sheet, int rowIndex, int col, BigDecimal amount, CellStyle style) {
        cell(sheet, rowIndex, col, null, amount == null ? BigDecimal.ZERO : amount, style);
    }

    /** 单元格单点: number 非空写数值 (金额), 否则写文本 (空串兜底) */
    private static void cell(Sheet sheet, int rowIndex, int col, String text, BigDecimal number, CellStyle style) {
        var row = sheet.getRow(rowIndex);
        if (row == null) {
            row = sheet.createRow(rowIndex);
        }
        var cell = row.createCell(col);
        if (number == null) {
            cell.setCellValue(OaTexts.text(text));
        } else {
            cell.setCellValue(number.doubleValue());
        }
        cell.setCellStyle(style);
    }

    private static XSSFFont font(XSSFWorkbook wb, boolean bold, short size) {
        XSSFFont font = wb.createFont();
        font.setFontName(PayrollMonthlyExportConstants.EXPORT_FONT_NAME);
        font.setBold(bold);
        font.setFontHeightInPoints(size);
        return font;
    }

    private static XSSFCellStyle headStyle(XSSFWorkbook wb, XSSFFont font, String fillHex) {
        XSSFCellStyle style = centerStyle(wb, font);
        style.setWrapText(true);
        if (fillHex != null) {
            style.setFillForegroundColor(new XSSFColor(HexFormat.of().parseHex(fillHex), null));
            style.setFillPattern(FillPatternType.SOLID_FOREGROUND);
        }
        return style;
    }

    private static CellStyle moneyStyle(XSSFWorkbook wb, XSSFFont font) {
        XSSFCellStyle style = centerStyle(wb, font);
        style.setDataFormat(wb.createDataFormat().getFormat(PayrollMonthlyExportConstants.EXPORT_MONEY_FORMAT));
        return style;
    }

    /** 居中 + 垂直居中 + 细边框 (表头/数据格共用底) */
    private static XSSFCellStyle centerStyle(XSSFWorkbook wb, XSSFFont font) {
        XSSFCellStyle style = wb.createCellStyle();
        style.setFont(font);
        style.setAlignment(HorizontalAlignment.CENTER);
        style.setVerticalAlignment(VerticalAlignment.CENTER);
        style.setBorderTop(BorderStyle.THIN);
        style.setBorderBottom(BorderStyle.THIN);
        style.setBorderLeft(BorderStyle.THIN);
        style.setBorderRight(BorderStyle.THIN);
        return style;
    }
}
