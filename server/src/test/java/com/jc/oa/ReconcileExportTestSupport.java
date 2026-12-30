package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.apache.poi.ss.usermodel.Cell;
import org.apache.poi.ss.usermodel.DataFormatter;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.usermodel.Workbook;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 对账看板导出集成测试夹具 (reconcile ticket 09): 二进制 POST 导出 + xlsx 重读助手
 * (表头定位/文本/金额/找行/全簿文本收集, 用于核对筛选一致与脱敏不泄露).
 */
@SuppressWarnings("unchecked")
abstract class ReconcileExportTestSupport extends ReconcileLedgerTestSupport {

    protected static final String EXPORT = "/api/reconcile/export";
    protected static final String SUPPLIER_BALANCES = "/api/settleSupplierBalances";
    protected static final String SHEET_TREND = "月度趋势";
    protected static final String SHEET_CUSTOMER = "客户汇总";
    protected static final String SHEET_SUPPLIER = "供应商汇总";
    protected static final String SHEET_PROJECT = "项目明细";

    protected ResponseEntity<byte[]> exportAs(String session, Map<String, Object> body) {
        return rest.exchange(EXPORT, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), byte[].class);
    }

    protected ResponseEntity<byte[]> exportOk(String session, Map<String, Object> body) {
        ResponseEntity<byte[]> resp = exportAs(session, body);
        assertThat(resp.getStatusCode().value()).as("export status").isEqualTo(200);
        assertThat(resp.getBody()).as("xlsx bytes").isNotNull();
        assertThat(resp.getBody()[0]).isEqualTo((byte) 'P');
        assertThat(resp.getBody()[1]).isEqualTo((byte) 'K');
        return resp;
    }

    protected XSSFWorkbook workbook(ResponseEntity<byte[]> resp) throws Exception {
        return new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()));
    }

    protected List<Map<String, Object>> supplierBalances(String session, String query) {
        String body = getAs(session, SUPPLIER_BALANCES + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = com.jayway.jsonpath.JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected static List<String> headers(Sheet sheet) {
        List<String> out = new ArrayList<>();
        Row row = sheet.getRow(0);
        if (row == null) {
            return out;
        }
        for (int c = 0; c < row.getLastCellNum(); c++) {
            out.add(cellText(row.getCell(c)));
        }
        return out;
    }

    protected static int col(Sheet sheet, String title) {
        List<String> hs = headers(sheet);
        int idx = hs.indexOf(title);
        assertThat(idx).as("sheet " + sheet.getSheetName() + " 缺列 " + title + " headers=" + hs)
                .isGreaterThanOrEqualTo(0);
        return idx;
    }

    protected static String cellText(Cell cell) {
        if (cell == null) {
            return "";
        }
        return new DataFormatter().formatCellValue(cell);
    }

    protected static String str(Sheet sheet, int rowIdx, String title) {
        Row row = sheet.getRow(rowIdx);
        return row == null ? "" : cellText(row.getCell(col(sheet, title)));
    }

    protected static Double num(Sheet sheet, int rowIdx, String title) {
        Row row = sheet.getRow(rowIdx);
        Cell cell = row == null ? null : row.getCell(col(sheet, title));
        if (cell == null || cell.getCellType() != org.apache.poi.ss.usermodel.CellType.NUMERIC) {
            return null;
        }
        return cell.getNumericCellValue();
    }

    /** 表头 + 数据行 (末行是否合计由调用方按 lastRowNum 判断) */
    protected static int lastDataRow(Sheet sheet, boolean hasTotal) {
        return sheet.getLastRowNum() - (hasTotal ? 1 : 0);
    }

    protected static int rowOf(Sheet sheet, String keyTitle, String keyValue) {
        int keyCol = col(sheet, keyTitle);
        for (int r = 1; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row != null && keyValue.equals(cellText(row.getCell(keyCol)))) {
                return r;
            }
        }
        throw new AssertionError("sheet " + sheet.getSheetName() + " 找不到 " + keyTitle + "=" + keyValue);
    }

    /** 全簿所有单元格文本拼串 (脱敏泄露断言用) */
    protected static String allText(Workbook wb) {
        StringBuilder sb = new StringBuilder();
        for (int s = 0; s < wb.getNumberOfSheets(); s++) {
            sb.append(sheetText(wb.getSheetAt(s)));
        }
        return sb.toString();
    }

    /** 单页所有单元格文本拼串 */
    protected static String sheetText(Sheet sheet) {
        StringBuilder sb = new StringBuilder();
        DataFormatter fmt = new DataFormatter();
        for (int r = 0; r <= sheet.getLastRowNum(); r++) {
            Row row = sheet.getRow(r);
            if (row == null) {
                continue;
            }
            for (int c = 0; c < row.getLastCellNum(); c++) {
                sb.append(fmt.formatCellValue(row.getCell(c))).append('\t');
            }
            sb.append('\n');
        }
        return sb.toString();
    }

    /** 项目明细表可见行项目集合 (排除合计行) */
    protected static List<String> projectKeys(Sheet sheet) {
        List<String> out = new ArrayList<>();
        int last = lastDataRow(sheet, true);
        for (int r = 1; r <= last; r++) {
            out.add(str(sheet, r, "统计月") + "|" + str(sheet, r, "项目编号"));
        }
        return out;
    }
}
