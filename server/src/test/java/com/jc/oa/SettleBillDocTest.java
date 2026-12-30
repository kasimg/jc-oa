package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import java.io.ByteArrayInputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTable;
import org.apache.poi.xwpf.usermodel.XWPFTableCell;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 结算单 Word 下载集成测试 (方案 §2.7 验收 2/5): 服务端现填 .docx (甲方原文/乙方三行/签署日期/
 * 合同号/计价单位列/数量定价乘积对得上才印/合计=单据金额/落款成单日), 供应商会话只能取自己的单。
 */
class SettleBillDocTest extends SettleTestSupport {

    private static final String DOC_MIME =
            "application/vnd.openxmlformats-officedocument.wordprocessingml.document";

    @Test
    void downloadsFilledDocxWithSupplierProfileAndAgreementSnapshot() throws Exception {
        seedSnapshotDocFixture();
        ResponseEntity<byte[]> resp = rest.exchange("/api/settle/bill-doc?id=SB-2607-S9101",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getHeaders().getContentType().toString()).isEqualTo(DOC_MIME);
        assertThat(resp.getHeaders().getFirst(HttpHeaders.CONTENT_DISPOSITION))
                .contains(".docx");
        assertThat(resp.getBody()).isNotNull();

        String text = textOf(resp.getBody());
        assertThat(text).contains("镇江嘉创网络科技有限公司", "镇江市京口区禹山路303号")
                .contains("龙口涵誉网络科技有限公司", "山东省烟台市龙口市徐福街道", "13800000000")
                .contains("【2024】年【2】月【3】日", "HT-HISTORIC")
                .doesNotContain("HT-9101")
                .contains(String.format("日期：%d年%d月%d日", LocalDate.now().getYear(),
                        LocalDate.now().getMonthValue(), LocalDate.now().getDayOfMonth()))
                .contains("计价单位", "桩项目", "106000.00", "队列", "计价备注", "Q-07", "含返工");
        assertThat(tableHeader(resp.getBody())).containsExactly(
                "序号", "项目名称", "执行环节", "数据类型", "计价单位", "队列", "计价备注",
                "合格数据量", "定价（含税）", "结算金额（元）");
        assertThat(tableRow(resp.getBody(), 1)).containsExactly(
                "1", "桩项目", "标注", "采集项目", "条", "Q-07", "含返工", "100", "1060",
                "106000.00");
    }

    private void seedSnapshotDocFixture() {
        insertSup(9101, "龙口涵誉网络科技有限公司", "张三", "4402****9101");
        jdbc.update("update sup_supplier set register_address = '山东省烟台市龙口市徐福街道' where id = 9101");
        insertBill(9501, "SB-2607-S9101", 9101, "龙口涵誉网络科技有限公司", "2026-07",
                "106000", "106000", "0", 1, null, null);
        jdbc.update("""
                update settle_bill set agreement_no = 'HT-HISTORIC', agreement_signed_on = DATE '2024-02-03',
                    agreement_date_source = 'PROFILE_AT_MIGRATION' where id = 9501
                """);
        insertApply(9301, "SA-2607-901", 9101, "龙口涵誉网络科技有限公司", 9101, "2026-07", 5, 1,
                "镇江嘉创", 1, "106000");
        insertLine(9301, "采集项目", "条", "100", "1060", "106000", "0");
        jdbc.update("update settle_apply_line set queue = 'Q-07', pricing_remark = '含返工' where apply_id = 9301");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'settle_apply_line', id, '{"stage":"标注"}'::jsonb
                from settle_apply_line where apply_id = 9301
                """);
        insertBillApply(9501, 9301);
    }

    @Test
    void supplierCannotDownloadAnotherSuppliersBill() {
        insertSup(9101, "别家供应商", "张三", "4402****9101");
        // insertSup 桩联系人手机号同值, 双档同例须错开 (uk_sup_contact_phone)
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "本家供应商", "李四", "4402****9102");
        insertBill(9501, "SB-2607-S9101", 9101, "别家供应商", "2026-07",
                "100", "100", "0", 1, null, null);
        long userId = ensureUser("settle_doc_sup", "结算文档供应商", SMOKE_PASSWORD);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9102", userId);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select u.id, r.id from sys_user u, sys_role r
                where u.username = ? and r.role_key = 'supplier'
                on conflict (user_id, role_id) do nothing
                """, "settle_doc_sup");
        String supCookie = loginSession("settle_doc_sup", SMOKE_PASSWORD);

        ResponseEntity<String> resp = rest.exchange("/api/settle/bill-doc?id=SB-2607-S9101",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(supCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("AUTH-403");
        assertThat(message(resp.getBody())).doesNotContain("上传");

        ResponseEntity<String> missing = rest.exchange("/api/settle/bill-doc?id=SB-404-NOPE",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(supCookie)), String.class);
        assertThat(code(missing.getBody())).isEqualTo("AUTH-403");
    }

    @Test
    void downloadChecksAuthBeforeLookupAndTrimsCode() {
        assertThat(code(docBody(cookie, "SB-404-NOPE"))).isEqualTo("STL-0001");
        insertSup(9101, "文档裁白供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-S9101", 9101, "文档裁白供应商", "2026-07", "100", "100", "0", 1, null, null);
        String noPoint = bindRole("doc_trim_nopoint", "文档裁白", "doc_trim_role", "pm", 5, "[]");
        assertThat(code(docBody(noPoint, "SB-404-NOPE"))).isEqualTo("AUTH-403");
        ResponseEntity<byte[]> ok = docBinary(cookie, " SB-2607-S9101 ");
        assertThat(ok.getStatusCode().value()).isEqualTo(200);
        assertThat(ok.getHeaders().getContentType().toString()).isEqualTo(DOC_MIME);
    }

    private static String textOf(byte[] docx) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
            List<String> parts = new ArrayList<>();
            doc.getParagraphs().forEach(p -> parts.add(p.getText()));
            for (XWPFTable table : doc.getTables()) {
                for (XWPFTableRow row : table.getRows()) {
                    for (XWPFTableCell cell : row.getTableCells()) {
                        parts.add(cell.getText());
                    }
                }
            }
            return String.join("\n", parts);
        }
    }

    private static List<String> tableHeader(byte[] docx) throws Exception {
        return tableRow(docx, 0);
    }

    private static List<String> tableRow(byte[] docx, int index) throws Exception {
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(docx))) {
            List<String> cells = new ArrayList<>();
            for (XWPFTableCell cell : doc.getTables().get(0).getRow(index).getTableCells()) {
                cells.add(cell.getText());
            }
            return cells;
        }
    }

    @Test
    void keepsSnapshotRowsWhenSameDetailChangedQueueOrPricingRemark() throws Exception {
        insertSup(9101, "快照分组供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-GRP", 9101, "快照分组供应商", "2026-07",
                "40", "40", "0", 1, null, null);
        insertApply(9301, "SA-2607-901", 9101, "快照分组供应商", 9101, "2026-07", 5, 1,
                "镇江嘉创", 1, "20");
        insertApply(9302, "SA-2607-902", 9101, "快照分组供应商", 9101, "2026-07", 5, 1,
                "镇江嘉创", 1, "20");
        insertLine(9301, "内容审核", "条", "10", "2", "20", "0");
        insertLine(9302, "内容审核", "条", "10", "2", "20", "0");
        jdbc.update("update settle_apply_line set combination_row_id = 101, queue = 'Q-01', "
                + "pricing_remark = '含返工' where apply_id = 9301");
        jdbc.update("update settle_apply_line set combination_row_id = 101, queue = 'Q-02', "
                + "pricing_remark = '普通' where apply_id = 9302");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'settle_apply_line', id, '{"stage":"标注"}'::jsonb
                from settle_apply_line where apply_id = 9301
                """);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'settle_apply_line', id, '{"stage":"质检"}'::jsonb
                from settle_apply_line where apply_id = 9302
                """);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);

        ResponseEntity<byte[]> resp = rest.exchange("/api/settle/bill-doc?id=SB-2607-GRP",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(tableRow(resp.getBody(), 1)).containsExactly(
                "1", "桩项目", "标注", "内容审核", "条", "Q-01", "含返工", "10", "2", "20.00");
        assertThat(tableRow(resp.getBody(), 2)).containsExactly(
                "2", "桩项目", "质检", "内容审核", "条", "Q-02", "普通", "10", "2", "20.00");
    }

    @Test
    void oldSettleMonthsEndpointRetired() {
        ResponseEntity<String> resp = rest.exchange("/api/settleMonths?tab=proj",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(404);
        assertThat(code(resp.getBody())).isEqualTo("COMMON-0002");
    }

    @Test
    void rejectsReturnedBillDoc() {
        insertSup(9101, "已退回供应商", "张三", "4402****9101");
        insertBill(9501, "SB-2607-RET", 9101, "已退回供应商", "2026-07",
                "100", "100", "0", 7, null, null);
        ResponseEntity<String> resp = rest.exchange("/api/settle/bill-doc?id=SB-2607-RET",
                HttpMethod.GET, new HttpEntity<>(cookieHeader(cookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("STL-0002");
    }

    @Test
    void internalDownloadRequiresReadPointAndProjectScope() {
        insertSup(9101, "文档权限供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-DOC-A", "文档项目甲", DOC_PM, SMOKE_NAME);
        insertProject(9102, "PRJ-DOC-B", "文档项目乙", DOC_OTHER_PM, SMOKE_NAME);
        insertApply(9301, "SA-DOC-1", 9101, "文档权限供应商", 9101, "2026-07", 5, 1,
                "镇江嘉创", 3, "100");
        insertApply(9302, "SA-DOC-2", 9101, "文档权限供应商", 9102, "2026-08", 5, 1,
                "镇江嘉创", 3, "100");
        insertBill(9501, "SB-DOC-A", 9101, "文档权限供应商", "2026-07", "100", "100", "0", 1, null, null);
        insertBillApply(9501, 9301);
        insertBill(9502, "SB-DOC-B", 9101, "文档权限供应商", "2026-08", "100", "100", "0", 1, null, null);
        insertBillApply(9502, 9302);

        String pm = bindRole("doc_pm_user", DOC_PM, "doc_pm_role", "pm", 5, "[\"act:settle.apply\"]");
        assertThat(docStatus(pm, "SB-DOC-A")).isEqualTo(200);
        assertThat(code(docBody(pm, "SB-DOC-B"))).isEqualTo("AUTH-403");

        String noPoint = bindRole("doc_nopoint_user", DOC_PM, "doc_nopoint_role", "pm", 5, "[]");
        assertThat(code(docBody(noPoint, "SB-DOC-A"))).isEqualTo("AUTH-403");

        String finance = bindRole("doc_finance_user", "文档财务", "doc_finance_role", "finance", 5,
                "[\"act:settle.finApprove\"]");
        assertThat(docStatus(finance, "SB-DOC-B")).isEqualTo(200);
    }

    private static final String DOC_PM = "文档PM甲";
    private static final String DOC_OTHER_PM = "文档PM乙";

    private String bindRole(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, SMOKE_PASSWORD);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 993, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, SMOKE_PASSWORD);
    }

    private ResponseEntity<byte[]> docBinary(String session, String code) {
        return rest.exchange("/api/settle/bill-doc?id=" + code, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), byte[].class);
    }

    private int docStatus(String session, String code) {
        return docBinary(session, code).getStatusCode().value();
    }

    private String docBody(String session, String code) {
        ResponseEntity<String> resp = rest.exchange("/api/settle/bill-doc?id=" + code, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

}
