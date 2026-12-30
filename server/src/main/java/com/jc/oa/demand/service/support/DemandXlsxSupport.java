package com.jc.oa.demand.service.support;

import com.jc.oa.common.web.CommonErrorCode;
import com.jc.oa.demand.DemandTexts;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.util.List;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/**
 * 需求明细 xlsx 写侧 (POI 原生造表, 复用 easyexcel 内嵌 poi; 照资产导出/考勤月报先例):
 * 首行表头 + 逐行文本格, 单工作表, 无下拉无合并。纯静态拆分件 (红线 16b 住 service/support/)。
 */
public final class DemandXlsxSupport {

    private DemandXlsxSupport() {
    }

    /** 表头 + 数据行 → xlsx 字节 (IO 失败折 SYS-500, 不吞) */
    public static byte[] build(String[] headers, List<List<String>> rows) {
        try (Workbook wb = new XSSFWorkbook(); ByteArrayOutputStream out = new ByteArrayOutputStream()) {
            Sheet sheet = wb.createSheet(DemandTexts.EXPORT_SHEET);
            headRow(sheet.createRow(0), headers);
            for (int i = 0; i < rows.size(); i++) {
                cellRow(sheet.createRow(i + 1), rows.get(i));
            }
            wb.write(out);
            return out.toByteArray();
        } catch (IOException e) {
            throw CommonErrorCode.SYSTEM_ERROR.of();
        }
    }

    private static void headRow(Row row, String[] headers) {
        for (int c = 0; c < headers.length; c++) {
            row.createCell(c).setCellValue(headers[c]);
        }
    }

    private static void cellRow(Row row, List<String> cells) {
        for (int c = 0; c < cells.size(); c++) {
            row.createCell(c).setCellValue(cells.get(c));
        }
    }
}