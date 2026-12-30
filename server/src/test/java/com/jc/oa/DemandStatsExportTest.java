package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.demand.DemandTexts;
import java.io.ByteArrayInputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 需求明细导出 (切片5, POST /api/demand/export): 列头逐格 = {@link DemandTexts#EXPORT_HEADERS}、
 * 行数/排序、无留言列、评分与代录列、文件名随月份、非管理点 403。
 */
@Tag("data-safety")
class DemandStatsExportTest extends DemandTestSupport {

    private static final String EXPORT = "/api/demand/export";

    @Test
    @DisplayName("按月导出: 文件名带月份, 表头逐格一致且无留言列, 行数=月内单, 处理说明/验收意见/综合分/代录列落值")
    void monthlyExportContentPinned() throws Exception {
        seedRows();
        ResponseEntity<byte[]> resp = export(mgrCookie, "2026-03");
        assertThat(fileNameOf(resp)).isEqualTo("需求明细-2026-03.xlsx");

        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()))) {
            Sheet sheet = wb.getSheet(DemandTexts.EXPORT_SHEET);
            Row head = sheet.getRow(0);
            assertThat(head.getLastCellNum()).isEqualTo((short) DemandTexts.EXPORT_HEADERS.length);
            for (int c = 0; c < DemandTexts.EXPORT_HEADERS.length; c++) {
                assertThat(head.getCell(c).getStringCellValue()).as("表头列 " + c)
                        .isEqualTo(DemandTexts.EXPORT_HEADERS[c]);
            }
            assertThat(Arrays.stream(DemandTexts.EXPORT_HEADERS).anyMatch(h -> h.contains("留言")))
                    .as("留言原文不进导出").isFalse();

            assertThat(sheet.getLastRowNum()).isEqualTo(2); // 表头 + 两条三月单 (四月单不出)
            Row first = sheet.getRow(1);  // 提交时间倒序: E2 (03-20) 先于 E1 (03-05)
            assertThat(first.getCell(0).getStringCellValue()).isEqualTo("E2");
            assertThat(first.getCell(3).getStringCellValue()).isEqualTo("中"); // 优先级
            assertThat(first.getCell(13).getStringCellValue()).isEqualTo("重"); // 工作量
            assertThat(first.getCell(14).getStringCellValue()).isEqualTo(DemandStatsFixture.NOTE_HANDLE);
            assertThat(first.getCell(15).getStringCellValue()).isEmpty();
            assertThat(first.getCell(20).getStringCellValue()).isEmpty(); // 强制完成无评价
            assertThat(first.getCell(21).getStringCellValue()).isEqualTo("是");

            Row second = sheet.getRow(2);
            assertThat(second.getCell(0).getStringCellValue()).isEqualTo("E1");
            assertThat(second.getCell(14).getStringCellValue()).isEqualTo(DemandStatsFixture.NOTE_HANDLE);
            assertThat(second.getCell(15).getStringCellValue()).isEqualTo(DemandStatsFixture.NOTE_ACCEPT);
            assertThat(second.getCell(16).getStringCellValue()).isEqualTo("4");
            assertThat(second.getCell(20).getStringCellValue()).isEqualTo("4.0");
            assertThat(second.getCell(21).getStringCellValue()).isEmpty();
        }
    }

    @Test
    @DisplayName("缺省月份 = 整表 (不静默只出当月), 文件名不带月份段")
    void exportWithoutMonthCoversAllRows() throws Exception {
        seedRows();
        ResponseEntity<byte[]> resp = export(mgrCookie, null);
        assertThat(fileNameOf(resp)).isEqualTo("需求明细.xlsx");
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()))) {
            assertThat(wb.getSheet(DemandTexts.EXPORT_SHEET).getLastRowNum()).isEqualTo(3);
        }
    }

    @Test
    @DisplayName("鉴权: 非管理点 (经办/路人) 403; 非法月份 COMMON-0001")
    void exportRequiresManagePoint() {
        seedRows();
        assertThat(postStatus(handlerCookie, EXPORT + "?month=2026-03", Map.of())).isEqualTo(403);
        assertThat(postStatus(noneCookie, EXPORT + "?month=2026-03", Map.of())).isEqualTo(403);
        String body = postAs(mgrCookie, EXPORT + "?month=2026-13", Map.of());
        assertThat(code(body)).isEqualTo("COMMON-0001");
    }

    private void seedRows() {
        DemandStatsFixture.seed(jdbc, "E1", "默认", subId, SUB_NAME, handlerId, HAND_NAME, 3,
                new String[]{"2026-03-05 09:00", "2026-03-06 09:00", "2026-03-07 09:00", "2026-03-08 09:00"},
                2, "2026-03-31", new int[]{4, 4, 4, 4}, false);
        DemandStatsFixture.seed(jdbc, "E2", "故障修复", subId, SUB_NAME, handlerId, HAND_NAME, 3,
                new String[]{"2026-03-20 09:00", "2026-03-21 09:00", "2026-03-22 09:00", "2026-03-23 09:00"},
                3, null, null, true);
        DemandStatsFixture.seed(jdbc, "E3", "默认", subId, SUB_NAME, handlerId, HAND_NAME, 0,
                new String[]{"2026-04-02 09:00", null, null, null}, null, null, null, false);
    }

    private ResponseEntity<byte[]> export(String session, String month) {
        String path = month == null ? EXPORT : EXPORT + "?month=" + month;
        ResponseEntity<byte[]> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(Map.of(), cookieHeader(session)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp;
    }

    /** Content-Disposition (RFC 5987) 解出展示文件名 */
    private static String fileNameOf(ResponseEntity<byte[]> resp) {
        String disposition = resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertThat(disposition).contains("attachment");
        String encoded = disposition.substring(disposition.indexOf("UTF-8''") + "UTF-8''".length());
        return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
    }
}