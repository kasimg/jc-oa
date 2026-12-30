package com.jc.oa;

import java.io.ByteArrayInputStream;
import java.net.URLDecoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.util.Map;
import org.apache.poi.ss.usermodel.Row;
import org.apache.poi.ss.usermodel.Sheet;
import org.apache.poi.ss.util.CellRangeAddress;
import org.apache.poi.xssf.usermodel.XSSFWorkbook;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单三 sheet 导出集成测试 (POST /api/settle/bill-export, bill.note 点复用):
 * 明细一申请一行 (同单多申请多行单信息重复, 表头逐格/金额数值格),
 * 汇总供应商×付款月 + 合计行, 付款历史一笔登记一行; 筛选四条件跟随 (state/month/payer/kw);
 * 非持有点 403; 文件名 RFC 5987 解出 = 结算单导出_当日.xlsx (前端落盘同名)。
 */
@Tag("data-safety")
public class SettleBillExportTest extends SettleTestSupport {

    private static final String EXPORT = "/api/settle/bill-export";

    /** 桩: 供应商 9101 + 项目 + 两张已结算申请 (各 200) + 待付款单 400 (mid200/end200) + 登记 150 */
    private void seedPaidBill() {
        insertSup(9101, "导出测供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-Q1", "导出测项目");
        insertApply(9301, "SA-2607-901", 9101, "导出测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "200");
        insertApply(9302, "SA-2607-902", 9101, "导出测供应商", 9101, "2026-07", 5, 1, "镇江嘉创", 3, "200");
        insertBill(9501, "SB-2607-S9101", 9101, "导出测供应商", "2026-07", "400", "200", "200", 2, null, null);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);
        assertThat(code(post("/api/settle/bill-pay-register",
                Map.of("id", "SB-2607-S9101", "date", "2026-08-15", "amount", 150, "note", "月中部分"))))
                .isEqualTo("OK");
    }

    @Test
    @DisplayName("三 sheet: 明细一申请一行 (单信息合并)/汇总三维含合计行/付款历史一笔一行")
    void exportContentPinned() throws Exception {
        seedPaidBill();
        ResponseEntity<byte[]> resp = export(Map.of());
        assertThat(fileNameOf(resp)).isEqualTo("结算单导出_" + LocalDate.now() + ".xlsx");
        assertThat(resp.getBody()[0]).isEqualTo((byte) 'P'); // zip 头 PK
        assertThat(resp.getBody()[1]).isEqualTo((byte) 'K');
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(resp.getBody()))) {
            assertThat(wb.getNumberOfSheets()).isEqualTo(3);
            assertDetailSheet(wb.getSheet("明细"));
            assertSummarySheet(wb.getSheet("汇总"));
            assertPaymentSheet(wb.getSheet("付款历史"));
        }
    }

    private void assertDetailSheet(Sheet detail) {
        Row head = detail.getRow(0);
        assertThat(head.getLastCellNum()).isEqualTo((short) 16);
        assertThat(head.getCell(0).getStringCellValue()).isEqualTo("结算单号");
        assertThat(head.getCell(9).getStringCellValue()).isEqualTo("申请单号");
        assertThat(head.getCell(14).getStringCellValue()).isEqualTo("结算金额（元）");
        assertThat(detail.getLastRowNum()).isEqualTo(2); // 表头 + 两申请行 (同单多申请多行)
        Row r1 = detail.getRow(1);
        assertThat(r1.getCell(0).getStringCellValue()).isEqualTo("SB-2607-S9101");
        assertThat(r1.getCell(1).getStringCellValue()).isEqualTo("导出测供应商");
        assertThat(r1.getCell(5).getStringCellValue()).isEqualTo("支付中");
        assertThat(r1.getCell(6).getNumericCellValue()).isEqualTo(400d);
        assertThat(r1.getCell(7).getNumericCellValue()).isEqualTo(150d);
        assertThat(r1.getCell(8).getNumericCellValue()).isEqualTo(250d);
        assertThat(r1.getCell(9).getStringCellValue()).isEqualTo("SA-2607-901");
        assertThat(r1.getCell(10).getStringCellValue()).isEqualTo("PRJ-Q1");
        assertThat(r1.getCell(11).getStringCellValue()).isEqualTo("2026-07");
        assertThat(r1.getCell(12).getStringCellValue()).isEqualTo("月中月末各半");
        assertThat(r1.getCell(13).getStringCellValue()).isEqualTo("已结算");
        assertThat(r1.getCell(14).getNumericCellValue()).isEqualTo(200d);
        assertThat(r1.getCell(15).getStringCellValue()).isEqualTo(SMOKE_NAME);
        Row r2 = detail.getRow(2);
        assertThat(r2.getCell(0)).isNull(); // 续行单信息留空待合并
        assertThat(r2.getCell(9).getStringCellValue()).isEqualTo("SA-2607-902");
        // 单信息列 0-8 纵向合并跨两申请行 (9 个合并区, 首行 1 末行 2)
        assertThat(detail.getNumMergedRegions()).isEqualTo(9);
        CellRangeAddress m = detail.getMergedRegion(0);
        assertThat(m.getFirstRow()).isEqualTo(1);
        assertThat(m.getLastRow()).isEqualTo(2);
        assertThat(m.getFirstColumn()).isEqualTo(0);
        assertThat(m.getLastColumn()).isEqualTo(0);
    }

    private void assertSummarySheet(Sheet summary) {
        assertThat(summary.getRow(0).getCell(0).getStringCellValue()).isEqualTo("供应商");
        assertThat(summary.getRow(0).getCell(2).getStringCellValue()).isEqualTo("打款公司");
        Row s = summary.getRow(1);
        assertThat(s.getCell(0).getStringCellValue()).isEqualTo("导出测供应商");
        assertThat(s.getCell(1).getStringCellValue()).isEqualTo("2026-07");
        assertThat(s.getCell(2).getStringCellValue()).isEqualTo("镇江嘉创");
        assertThat(s.getCell(3).getNumericCellValue()).isEqualTo(1d);
        assertThat(s.getCell(4).getNumericCellValue()).isEqualTo(400d);
        assertThat(s.getCell(5).getNumericCellValue()).isEqualTo(150d);
        assertThat(s.getCell(6).getNumericCellValue()).isEqualTo(250d);
        Row total = summary.getRow(2);
        assertThat(total.getCell(0).getStringCellValue()).isEqualTo("合计");
        assertThat(total.getCell(4).getNumericCellValue()).isEqualTo(400d);
        assertThat(total.getCell(6).getNumericCellValue()).isEqualTo(250d);
    }

    private void assertPaymentSheet(Sheet payment) {
        assertThat(payment.getRow(0).getCell(8).getStringCellValue()).isEqualTo("付款日期");
        assertThat(payment.getLastRowNum()).isEqualTo(1); // 表头 + 一笔登记
        Row p = payment.getRow(1);
        assertThat(p.getCell(0).getStringCellValue()).isEqualTo("SB-2607-S9101");
        assertThat(p.getCell(5).getNumericCellValue()).isEqualTo(400d);
        assertThat(p.getCell(6).getNumericCellValue()).isEqualTo(150d);
        assertThat(p.getCell(7).getNumericCellValue()).isEqualTo(250d);
        assertThat(p.getCell(8).getStringCellValue()).isEqualTo("2026-08-15");
        assertThat(p.getCell(9).getNumericCellValue()).isEqualTo(150d);
        assertThat(p.getCell(10).getStringCellValue()).isEqualTo(SMOKE_NAME);
        assertThat(p.getCell(11).getStringCellValue()).isEqualTo("月中部分");
        assertThat(p.getCell(12).getStringCellValue()).isNotEmpty(); // 登记时间
    }

    @Test
    @DisplayName("筛选四条件跟随: state/month/payer/kw 命中出申请行, 不命中只出表头+合计零行")
    void filtersFollowPageCriteria() throws Exception {
        seedPaidBill();
        assertThat(detailRows(Map.of("state", "支付中"))).isEqualTo(2); // 一单两申请
        assertThat(detailRows(Map.of("state", "待付款"))).isEqualTo(0);
        assertThat(detailRows(Map.of("month", "2026-07"))).isEqualTo(2);
        assertThat(detailRows(Map.of("month", "2026-08"))).isEqualTo(0);
        assertThat(detailRows(Map.of("payer", "镇江嘉创"))).isEqualTo(2);
        assertThat(detailRows(Map.of("payer", "毕节嘉创"))).isEqualTo(0);
        assertThat(detailRows(Map.of("kw", "SB-2607"))).isEqualTo(2);
        assertThat(detailRows(Map.of("kw", "导出测供应商"))).isEqualTo(2);
        assertThat(detailRows(Map.of("kw", "不存在的关键词"))).isEqualTo(0);
    }

    @Test
    @DisplayName("汇总三维归并: 同供应商同月不同打款公司分行, 合计行跨组求和")
    void summaryGroupsBySupplierMonthPayer() throws Exception {
        seedPaidBill();
        // 第二单同供应商同月不同打款公司: 先以已退回态插 (豁免部分唯一索引), 再改打款公司与状态
        insertBill(9502, "SB-2607-S9101-B", 9101, "导出测供应商", "2026-07", "200", "0", "200", 7, null, null);
        jdbc.update("update settle_bill set payer_name = '毕节嘉创', status = 2,"
                + " payer_id = (select id from settle_payer where name = '毕节嘉创') where id = 9502");
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(export(Map.of()).getBody()))) {
            Sheet summary = wb.getSheet("汇总");
            assertThat(summary.getLastRowNum()).isEqualTo(3); // 表头 + 两组 + 合计
            Row g1 = summary.getRow(1);
            Row g2 = summary.getRow(2);
            assertThat(g1.getCell(0).getStringCellValue()).isEqualTo("导出测供应商");
            assertThat(g1.getCell(1).getStringCellValue()).isEqualTo("2026-07");
            assertThat(g1.getCell(2).getStringCellValue()).isEqualTo("毕节嘉创"); // 排序 payMonth 倒序→供应商→打款公司
            assertThat(g1.getCell(4).getNumericCellValue()).isEqualTo(200d);
            assertThat(g1.getCell(5).getNumericCellValue()).isEqualTo(0d);
            assertThat(g2.getCell(2).getStringCellValue()).isEqualTo("镇江嘉创");
            assertThat(g2.getCell(4).getNumericCellValue()).isEqualTo(400d);
            assertThat(g2.getCell(5).getNumericCellValue()).isEqualTo(150d);
            Row total = summary.getRow(3);
            assertThat(total.getCell(3).getNumericCellValue()).isEqualTo(2d);
            assertThat(total.getCell(4).getNumericCellValue()).isEqualTo(600d);
            assertThat(total.getCell(5).getNumericCellValue()).isEqualTo(150d);
            assertThat(total.getCell(6).getNumericCellValue()).isEqualTo(450d);
        }
    }

    @Test
    @DisplayName("鉴权: 非 bill.note 持有者 (路人/供应商角色) 403")
    void exportRequiresBillNotePoint() {
        seedPaidBill();
        ensureUser("export_nobody", "导出路人", SMOKE_PASSWORD);
        assertThat(postStatus(loginSession("export_nobody", SMOKE_PASSWORD), EXPORT, Map.of())).isEqualTo(403);
        long uid = ensureUser("export_sup", "导出供应商", SMOKE_PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101", uid);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = 'export_sup' and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """);
        assertThat(postStatus(loginSession("export_sup", SMOKE_PASSWORD), EXPORT, Map.of())).isEqualTo(403);
    }


    @Test
    @DisplayName("未选状态默认排除已退回; 非法状态返回参数错误; 显式已退回只进明细不进汇总")
    void returnedBillsExcludedFromDefaultAndSummary() throws Exception {
        seedPaidBill();
        insertBill(9502, "SB-2607-RET", 9101, "导出测供应商", "2026-08", "300", "300", "0", 7, null, null);
        insertPayment(9502, "2026-08-01", "300", "已退", SMOKE_NAME);
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(export(Map.of()).getBody()))) {
            Sheet detail = wb.getSheet("明细");
            assertThat(detail.getLastRowNum()).isEqualTo(2); // 仅在用单两申请行
            assertThat(detail.getRow(1).getCell(0).getStringCellValue()).isEqualTo("SB-2607-S9101");
            Sheet summary = wb.getSheet("汇总");
            assertThat(summary.getRow(1).getCell(4).getNumericCellValue()).isEqualTo(400d);
            Row total = summary.getRow(2);
            assertThat(total.getCell(3).getNumericCellValue()).isEqualTo(1d);
            assertThat(total.getCell(4).getNumericCellValue()).isEqualTo(400d);
        }
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(export(Map.of("state", "已退回")).getBody()))) {
            Sheet detail = wb.getSheet("明细");
            assertThat(detail.getLastRowNum()).isEqualTo(1);
            assertThat(detail.getRow(1).getCell(0).getStringCellValue()).isEqualTo("SB-2607-RET");
            Sheet summary = wb.getSheet("汇总");
            assertThat(summary.getRow(0).getCell(0).getStringCellValue()).isEqualTo("供应商");
            assertThat(summary.getRow(1).getCell(0).getStringCellValue()).isEqualTo("合计");
            assertThat(summary.getRow(1).getCell(3).getNumericCellValue()).isEqualTo(0d);
            assertThat(summary.getRow(1).getCell(4).getNumericCellValue()).isEqualTo(0d);
        }
        ResponseEntity<String> bad = rest.exchange(EXPORT, HttpMethod.POST,
                new HttpEntity<>(Map.of("state", "不存在状态"), cookieHeader(cookie)), String.class);
        assertThat(bad.getStatusCode().value()).isEqualTo(200);
        assertThat(code(bad.getBody())).isEqualTo("STL-0005");
    }

    private ResponseEntity<byte[]> export(Map<String, Object> body) {
        ResponseEntity<byte[]> resp = rest.exchange(EXPORT, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(cookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp;
    }

    private int detailRows(Map<String, Object> filters) throws Exception {
        try (XSSFWorkbook wb = new XSSFWorkbook(new ByteArrayInputStream(export(filters).getBody()))) {
            return wb.getSheet("明细").getLastRowNum(); // 0 = 只表头
        }
    }

    private int postStatus(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class).getStatusCode().value();
    }

    /** Content-Disposition (RFC 5987) 解出展示文件名 (DemandStatsExportTest 同式) */
    private static String fileNameOf(ResponseEntity<byte[]> resp) {
        String disposition = resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION);
        assertThat(disposition).contains("attachment");
        String encoded = disposition.substring(disposition.indexOf("UTF-8''") + "UTF-8''".length());
        return URLDecoder.decode(encoded, StandardCharsets.UTF_8);
    }
}