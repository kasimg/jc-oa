package com.jc.oa;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;

/** 历史计价台账导出测试 xlsx 读取帮手. */
final class PricingHistoryXlsxUtil {

    private PricingHistoryXlsxUtil() {
    }

    static String bytesText(byte[] bytes) {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            StringBuilder sb = new StringBuilder();
            DataFormatter fmt = new DataFormatter();
            for (int s = 0; s < wb.getNumberOfSheets(); s++) {
                Sheet sheet = wb.getSheetAt(s);
                for (int r = 0; r <= sheet.getLastRowNum(); r++) {
                    Row row = sheet.getRow(r);
                    if (row == null) {
                        continue;
                    }
                    for (int c = 0; c < row.getLastCellNum(); c++) {
                        Cell cell = row.getCell(c);
                        sb.append(fmt.formatCellValue(cell)).append('\t');
                    }
                    sb.append('\n');
                }
            }
            return sb.toString();
        } catch (Exception e) {
            throw new AssertionError("读取导出 xlsx 失败", e);
        }
    }

    static String headerLine(byte[] bytes) {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(bytes))) {
            Sheet sheet = wb.getSheetAt(0);
            Row row = sheet.getRow(0);
            DataFormatter fmt = new DataFormatter();
            List<String> headers = new ArrayList<>();
            for (int c = 0; c < row.getLastCellNum(); c++) {
                headers.add(fmt.formatCellValue(row.getCell(c)));
            }
            return String.join("|", headers);
        } catch (Exception e) {
            throw new AssertionError("读取导出 xlsx 表头失败", e);
        }
    }
}
