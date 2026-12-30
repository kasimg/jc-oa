package com.jc.oa.settle.service.support;

import com.jc.oa.common.base.OaMoneyUtils;
import com.jc.oa.common.web.CommonErrorCode;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.math.BigDecimal;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.CellStyle;
import org.apache.poi.ss.usermodel.Font;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 对账看板导出 xlsx 写侧 (ticket 09): 通用多 sheet 表 (表头 + 数据/合计行), 金额数值格 #,##0.00;
 * 单元格值 BigDecimal → 金额数值格, String → 文本, null → 空. 纯静态拆分件 (红线 16b 住 service/support/).
 */
public final class SettleReconcileExportXlsxSupport {

    /** 单页: sheet 名 + 表头 + 行 (每行与表头同序; 合计行由调用方作为末行传入) */
    public record SheetData(String name, List<String> headers, List<List<Object>> rows) {
    }

    private SettleReconcileExportXlsxSupport() {
    }

    /** 多页工作簿 → xlsx 字节 (IO 失败折 SYS-500, 不吞) */
    public static byte[] build(List<SheetData> sheets) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            CellStyle head = headStyle(wb);
            CellStyle money = moneyStyle(wb);
            CellStyle integer = integerStyle(wb);
            for (SheetData data : sheets) {
                writeSheet(wb, head, money, integer, data);
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw CommonErrorCode.SYSTEM_ERROR.of();
        }
    }

    private static void writeSheet(Workbook wb, CellStyle head, CellStyle money, CellStyle integer,
            SheetData data) {
        Sheet sheet = wb.createSheet(data.name());
        sheet.setDefaultColumnWidth(14);
        Row header = sheet.createRow(0);
        for (int c = 0; c < data.headers().size(); c++) {
            Cell cell = header.createCell(c);
            cell.setCellValue(data.headers().get(c));
            cell.setCellStyle(head);
        }
        for (int r = 0; r < data.rows().size(); r++) {
            Row row = sheet.createRow(r + 1);
            List<Object> values = data.rows().get(r);
            for (int c = 0; c < values.size(); c++) {
                writeCell(row, c, values.get(c), money, integer);
            }
        }
    }

    private static void writeCell(Row row, int col, Object value, CellStyle money, CellStyle integer) {
        Cell cell = row.createCell(col);
        if (value instanceof BigDecimal amount) {
            cell.setCellValue(OaMoneyUtils.excelNumber(amount));
            cell.setCellStyle(money);
        } else if (value instanceof Integer || value instanceof Long) {
            cell.setCellValue(((Number) value).longValue());
            cell.setCellStyle(integer);
        } else if (value instanceof Number number) {
            cell.setCellValue(OaMoneyUtils.excelNumber(number));
            cell.setCellStyle(money);
        } else if (value != null) {
            cell.setCellValue(String.valueOf(value));
        }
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
        style.setDataFormat(wb.createDataFormat().getFormat("#,##0.00"));
        return style;
    }

    private static CellStyle integerStyle(Workbook wb) {
        CellStyle style = wb.createCellStyle();
        style.setDataFormat(wb.createDataFormat().getFormat("0"));
        return style;
    }
}
