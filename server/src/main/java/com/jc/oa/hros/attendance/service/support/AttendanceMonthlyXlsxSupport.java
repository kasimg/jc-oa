package com.jc.oa.hros.attendance.service.support;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.attendance.AttendanceArchiveConstants;
import com.jc.oa.hros.attendance.AttendanceErrorCode;
import com.jc.oa.hros.attendance.dto.AttendanceMonthlyView;
import com.jc.oa.hros.attendance.service.support.AttendanceMonthlyGridSupport.GridRow;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.HorizontalAlignment;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 考勤月报 xlsx 装配 (V199 E4, 对齐「考勤月报模板.xlsx」两页; POI 原生造表, 复用 easyexcel 内嵌 poi 5.2.5):
 * 页1 「N月」: 标题行 + 表头两行 (序号/姓名/星期·日期/1..月末/出勤/请假·min/加班·min/缺勤/迟到早退/公差/备注)
 *   + 每人两行 (日常 = 日格文案 + 行汇总; 加班 = 当日入账加班 min), 序号/姓名/汇总列纵向合并;
 * 页2 「年假统计」: 姓名/入职时间/去年剩余年假/当年年假天数/1..12月/总计/剩余年假。
 * 纯静态拆分件 (红线 16b 住 service/support/); 取数由 AttendanceReportExportService 装好传入。
 */
public final class AttendanceMonthlyXlsxSupport {

    /** 年假统计一行 (monthUsed 下标 0..11 = 1..12 月) */
    public record AnnualRow(String employeeName, LocalDate hireDate, BigDecimal lastYearLeft,
            BigDecimal granted, List<BigDecimal> monthUsed, BigDecimal remaining) {
    }

    /** 固定列位: A 序号 B 姓名 C 星期/日期标签, D 起日格; 汇总 7 列紧随日格 */
    private static final int COL_DAY_START = 3;
    private static final int SUMMARY_COLS = 7;
    private static final int HEADER_ROW = 2;
    private static final int DATE_ROW = 3;
    private static final int FIRST_DATA_ROW = 4;
    private static final int MONTHS = 12;

    private AttendanceMonthlyXlsxSupport() {
    }

    /** 两页工作簿 → 字节 (IO 失败折导出路径非法码, 不吞) */
    public static byte[] build(YearMonth ym, List<GridRow> rows, List<AnnualRow> annual) {
        List<LocalDate> dates = new java.util.ArrayList<>();
        for (int d = 1; d <= ym.lengthOfMonth(); d++) {
            dates.add(ym.atDay(d));
        }
        return build(ym, String.format(AttendanceArchiveConstants.XLSX_TITLE_TEMPLATE,
                ym.getYear(), ym.getMonthValue()), dates, false, rows, annual);
    }

    /** 排班周期 21~20 网格 (日期表头 M/D, 标题带周期区间); 年假统计页口径不变 */
    public static byte[] buildPeriod(YearMonth label, String title, List<LocalDate> dates,
            List<GridRow> rows, List<AnnualRow> annual) {
        return build(label, title, dates, true, rows, annual);
    }

    private static byte[] build(YearMonth ym, String title, List<LocalDate> dates,
            boolean periodLabels, List<GridRow> rows, List<AnnualRow> annual) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle center = wb.createCellStyle();
            center.setAlignment(HorizontalAlignment.CENTER);
            gridSheet(wb, center, ym, title, dates, periodLabels, rows);
            annualSheet(wb, center, ym.getYear(), annual);
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw AttendanceErrorCode.EXPORT_PATH_INVALID.of();
        }
    }

    /** 页1 月报网格 */
    private static void gridSheet(Workbook wb, CellStyle center, YearMonth ym, String title,
            List<LocalDate> dates, boolean periodLabels, List<GridRow> rows) {
        Sheet sheet = wb.createSheet(String.format(AttendanceArchiveConstants.XLSX_SHEET_MONTH_TEMPLATE, ym.getMonthValue()));
        int days = dates.size();
        int lastCol = COL_DAY_START + days + SUMMARY_COLS - 1;
        cell(sheet.createRow(0), 0, title, center);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, lastCol));
        gridHeader(sheet, center, dates, periodLabels);
        int r = FIRST_DATA_ROW;
        for (int i = 0; i < rows.size(); i++, r += 2) {
            gridEmployee(sheet, center, rows.get(i), i + 1, r, days);
        }
    }

    /** 表头两行: 序号/姓名/星期 + 周几单字; 日期 + 1..N (周期= M/D); 汇总七列 */
    private static void gridHeader(Sheet sheet, CellStyle center, List<LocalDate> dates,
            boolean periodLabels) {
        int days = dates.size();
        Row head = sheet.createRow(HEADER_ROW);
        Row date = sheet.createRow(DATE_ROW);
        cell(head, 0, AttendanceArchiveConstants.XLSX_HEAD_SEQ, center);
        cell(head, 1, AttendanceArchiveConstants.XLSX_HEAD_NAME, center);
        cell(head, 2, AttendanceArchiveConstants.XLSX_HEAD_WEEKDAY, center);
        cell(date, 2, AttendanceArchiveConstants.XLSX_HEAD_DATE, center);
        for (int d = 0; d < days; d++) {
            LocalDate dayDate = dates.get(d);
            cell(head, COL_DAY_START + d, AttendanceMonthlyGridSupport.weekdayText(dayDate), center);
            cell(date, COL_DAY_START + d, periodLabels
                    ? dayDate.getMonthValue() + "/" + dayDate.getDayOfMonth()
                    : String.valueOf(dayDate.getDayOfMonth()), center);
        }
        String[] summary = {AttendanceArchiveConstants.XLSX_HEAD_ATTEND, AttendanceArchiveConstants.XLSX_HEAD_LEAVE_MIN,
            AttendanceArchiveConstants.XLSX_HEAD_OVERTIME_MIN, AttendanceArchiveConstants.XLSX_HEAD_ABSENT,
            AttendanceArchiveConstants.XLSX_HEAD_LATE_EARLY, AttendanceArchiveConstants.XLSX_HEAD_TRIP,
            AttendanceArchiveConstants.XLSX_HEAD_REMARK};
        for (int i = 0; i < summary.length; i++) {
            cell(head, COL_DAY_START + days + i, summary[i], center);
            sheet.addMergedRegion(new CellRangeAddress(HEADER_ROW, DATE_ROW, COL_DAY_START + days + i,
                    COL_DAY_START + days + i));
        }
        sheet.addMergedRegion(new CellRangeAddress(HEADER_ROW, DATE_ROW, 0, 0));
        sheet.addMergedRegion(new CellRangeAddress(HEADER_ROW, DATE_ROW, 1, 1));
    }

    /** 一人两行: 日常 (文案 + 汇总) / 加班 (当日 min); 序号/姓名/汇总列纵向合并 */
    private static void gridEmployee(Sheet sheet, CellStyle center, GridRow row, int seq, int r, int days) {
        Row daily = sheet.createRow(r);
        Row overtime = sheet.createRow(r + 1);
        cell(daily, 0, String.valueOf(seq), center);
        cell(daily, 1, OaTexts.text(row.employeeName()), center);
        cell(daily, 2, AttendanceArchiveConstants.GRID_ROW_DAILY, center);
        cell(overtime, 2, AttendanceArchiveConstants.GRID_ROW_OVERTIME, center);
        for (int d = 0; d < days; d++) {
            cell(daily, COL_DAY_START + d, row.cells().get(d), center);
            int minutes = row.overtimeCells().get(d);
            cell(overtime, COL_DAY_START + d, minutes > 0 ? String.valueOf(minutes) : OaConstants.EMPTY, center);
        }
        AttendanceMonthlyView m = row.monthly();
        int base = COL_DAY_START + days;
        String[] summary = {attendText(m.attendDays()), num(m.leaveMinutes()), num(m.overtimeMinutes()), num(m.absentDays()),
            num(intOf(m.lateCount()) + intOf(m.earlyCount())), num(m.tripMinutes()), OaTexts.text(row.remark())};
        for (int i = 0; i < summary.length; i++) {
            cell(daily, base + i, summary[i], center);
            sheet.addMergedRegion(new CellRangeAddress(r, r + 1, base + i, base + i));
        }
        sheet.addMergedRegion(new CellRangeAddress(r, r + 1, 0, 0));
        sheet.addMergedRegion(new CellRangeAddress(r, r + 1, 1, 1));
    }

    /** 页2 年假统计 */
    private static void annualSheet(Workbook wb, CellStyle center, int year, List<AnnualRow> rows) {
        Sheet sheet = wb.createSheet(AttendanceArchiveConstants.XLSX_SHEET_ANNUAL);
        int lastCol = 4 + MONTHS + 1;
        cell(sheet.createRow(0), 0, String.format(AttendanceArchiveConstants.XLSX_ANNUAL_TITLE_TEMPLATE, year), center);
        sheet.addMergedRegion(new CellRangeAddress(0, 0, 0, lastCol));
        Row head = sheet.createRow(1);
        cell(head, 0, AttendanceArchiveConstants.XLSX_HEAD_NAME, center);
        cell(head, 1, AttendanceArchiveConstants.XLSX_HEAD_HIRE_DATE, center);
        cell(head, 2, AttendanceArchiveConstants.XLSX_HEAD_LAST_YEAR_LEFT, center);
        cell(head, 3, String.format(AttendanceArchiveConstants.XLSX_ANNUAL_DAYS_TEMPLATE, year), center);
        for (int m = 1; m <= MONTHS; m++) {
            cell(head, 3 + m, String.format(AttendanceArchiveConstants.XLSX_MONTH_COL_TEMPLATE, m), center);
        }
        cell(head, 4 + MONTHS, AttendanceArchiveConstants.XLSX_HEAD_TOTAL, center);
        cell(head, lastCol, AttendanceArchiveConstants.XLSX_HEAD_ANNUAL_LEFT, center);
        int r = 2;
        for (AnnualRow row : rows) {
            annualEmployee(sheet.createRow(r++), center, row);
        }
    }

    private static void annualEmployee(Row line, CellStyle center, AnnualRow row) {
        cell(line, 0, OaTexts.text(row.employeeName()), center);
        cell(line, 1, row.hireDate() == null ? OaConstants.EMPTY : row.hireDate().format(OaTime.DATE), center);
        cell(line, 2, dec(row.lastYearLeft()), center);
        cell(line, 3, dec(row.granted()), center);
        BigDecimal total = BigDecimal.ZERO;
        for (int m = 0; m < MONTHS; m++) {
            BigDecimal used = row.monthUsed().get(m);
            total = total.add(used == null ? BigDecimal.ZERO : used);
            cell(line, 4 + m, used == null || used.signum() == 0 ? OaConstants.EMPTY : dec(used), center);
        }
        cell(line, 4 + MONTHS, dec(total), center);
        cell(line, 5 + MONTHS, dec(row.remaining()), center);
    }

    private static void cell(Row row, int col, String value, CellStyle style) {
        Cell cell = row.createCell(col);
        cell.setCellValue(OaTexts.text(value));
        cell.setCellStyle(style);
    }

    private static String num(Integer value) {
        return value == null || value == 0 ? OaConstants.EMPTY : String.valueOf(value);
    }

    /** 实出勤列文本 (小数去尾零; 0 仍空) */
    private static String attendText(BigDecimal value) {
        return value == null || value.signum() == 0 ? OaConstants.EMPTY
                : value.stripTrailingZeros().toPlainString();
    }

    private static String dec(BigDecimal value) {
        return value == null ? OaConstants.EMPTY : value.stripTrailingZeros().toPlainString();
    }

    private static int intOf(Integer value) {
        return value == null ? 0 : value;
    }
}
