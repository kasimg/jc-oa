package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AR 写链集成测试 (D-ar 契约 §2) —— 开票三写原子性 (发票+应收+项目推进, 含项目非已对账
 * 不推的反例)、confirm-pay 二次拒绝 + 跨域推已开票→已收款、finish-entry 状态闸、
 * 手动录入月内递增、催收计数留痕、结算单追加。act 文案与契约逐字断言。
 */
public class ArFlowTest extends ArTestSupport {

    @Autowired
    JdbcTemplate jdbc;

    /** 当前月的单号前缀 (服务端生成 AR-yymm-NN 月内递增) */
    private static String arPrefix() {
        return "AR-" + LocalDate.now().format(DateTimeFormatter.ofPattern("yyMM")) + "-";
    }

    @Test
    @SuppressWarnings("unchecked")
    void invoiceLaunchWritesThreeTablesAndAdvancesProject() {
        insertCust(9101, "AR开票客户");
        insertProject(9101, "PRJ-F1", "AR 开票项目", 3, 9101L); // 已对账(3)

        String body = post("/api/ar/invoice-launch", launchBody("PRJ-F1", "INV-FLOW-01", "2026-11-15", "123000"));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> data = JsonPath.parse(body).read("$.data");
        // ① 发票行: 真实票号/票面开票日期 (不再自动生成票号或取当天)、开票主体、待关联结算
        Map<String, Object> inv = (Map<String, Object>) data.get("inv");
        assertThat(inv).containsEntry("no", "INV-FLOW-01").containsEntry("dir", "销项")
                .containsEntry("pay", "未收款").containsEntry("tax", "6%")
                .containsEntry("date", "2026-11-15")
                .containsEntry("type", "专票").containsEntry("deduct", "全额抵扣")
                .containsEntry("proj", "PRJ-F1").containsEntry("customer", "9101")
                .containsEntry("sellerName", "测试开票主体有限公司")
                .containsEntry("linkStatus", "待关联结算");
        assertThat(inv.get("amount")).isEqualTo("123000.00");
        // ② 应收行: state=已录入、due/gotAt 空、关联发票号、log 逐字
        Map<String, Object> ar = (Map<String, Object>) data.get("ar");
        assertThat(ar).containsEntry("state", "已录入").containsEntry("due", "")
                .containsEntry("gotAt", "").containsEntry("invoice", "INV-FLOW-01")
                .containsEntry("dunning", 0).containsEntry("proj", "PRJ-F1");
        assertThat((String) ar.get("id")).startsWith(arPrefix());
        List<Map<String, Object>> logs = (List<Map<String, Object>>) ar.get("logs");
        assertThat(logs).hasSize(1);
        assertThat(logs.get(0)).containsEntry("what", "开票并生成待收款").containsEntry("who", SMOKE_NAME);
        // ③ 项目推进 已对账→已开票 + prj_change_log 留痕 (arAdvanceProj detail 格式逐字)
        Integer status = jdbc.queryForObject(
                "select status from prj_project where id = 9101", Integer.class);
        assertThat(status).isEqualTo(4);
        Integer logCount = jdbc.queryForObject(
                "select count(*) from prj_change_log where project_id = 9101", Integer.class);
        assertThat(logCount).isEqualTo(1);
        String detail = jdbc.queryForObject(
                "select detail from prj_change_log where project_id = 9101", String.class);
        assertThat(detail).isEqualTo("已对账 → 已开票（AR 开票并生成待收款）");
    }

    @Test
    void invoiceLaunchSkipsProjectNotAtSettledState() {
        insertCust(9101, "AR开票客户");
        insertProject(9102, "PRJ-F2", "执行中项目", 1, 9101L); // 执行中(1), 非已对账

        // 反例: 项目非已对账, 开票照写两张表但项目不动、零留痕 (arAdvanceProj 闸口静默不推)
        assertThat(code(post("/api/ar/invoice-launch", launchBody("PRJ-F2", "INV-FLOW-02", "2026-11-16", "5000"))))
                .isEqualTo("OK");
        assertThat(code(post("/api/ar/invoice-launch", launchBody("PRJ-F2", "INV-FLOW-03", "2026-11-17", "5000"))))
                .isEqualTo("OK");
        Integer status = jdbc.queryForObject(
                "select status from prj_project where id = 9102", Integer.class);
        assertThat(status).isEqualTo(1);
        Integer logCount = jdbc.queryForObject(
                "select count(*) from prj_change_log where project_id = 9102", Integer.class);
        assertThat(logCount).isEqualTo(0);
        Integer invCount = jdbc.queryForObject("select count(*) from fin_invoice", Integer.class);
        assertThat(invCount).isEqualTo(2);
    }

    @Test
    @SuppressWarnings("unchecked")
    void confirmPayAdvancesProjectAndRejectsSecondConfirm() {
        insertCust(9101, "AR开票客户");
        insertProject(9103, "PRJ-F3", "已开票项目", 4, 9101L); // 已开票(4)
        insertReceivable(9301, "AR-2601-01", 9101, "AR开票客户", 9103L, "88000", 1, null, null, null);

        String body = post("/api/ar/confirm-pay",
                Map.of("id", "AR-2601-01", "receivedOn", "2026-11-20"));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(body).read("$.data");
        assertThat(ar).containsEntry("state", "已回款").containsEntry("gotAt", "2026-11-20");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) ar.get("logs");
        assertThat(logs.get(0)).containsEntry("what", "确认收款到账");
        // 跨域: 已开票(4) → 已收款(5) + 留痕
        Integer status = jdbc.queryForObject(
                "select status from prj_project where id = 9103", Integer.class);
        assertThat(status).isEqualTo(5);
        String detail = jdbc.queryForObject(
                "select detail from prj_change_log where project_id = 9103", String.class);
        assertThat(detail).isEqualTo("已开票 → 已收款（AR 确认收款）");
        // 二次确认 → AR-0002 (不可撤回)
        assertThat(code(post("/api/ar/confirm-pay",
                Map.of("id", "AR-2601-01", "receivedOn", "2026-11-21")))).isEqualTo("AR-0002");
    }

    @Test
    @SuppressWarnings("unchecked")
    void finishEntryOnlyFromOrganizingState() {
        insertCust(9101, "AR开票客户");
        insertReceivable(9302, "AR-2602-01", 9101, "AR开票客户", null, "66000", 0, null, null, null);

        String body = post("/api/ar/finish-entry",
                Map.of("id", "AR-2602-01", "invoice", "25********09", "due", "2026-11-30"));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(body).read("$.data");
        assertThat(ar).containsEntry("state", "已录入").containsEntry("invoice", "25********09")
                .containsEntry("due", "2026-11-30");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) ar.get("logs");
        assertThat(logs.get(0)).containsEntry("what", "录入完成, 进入回款跟踪");
        // 状态闸: 已录入再跑 → AR-0003
        assertThat(code(post("/api/ar/finish-entry", Map.of("id", "AR-2602-01",
                "invoice", "X", "due", "2026-12-01")))).isEqualTo("AR-0003");
    }

    @Test
    @SuppressWarnings("unchecked")
    void manualEntryCreatesEnteredRowWithMonthlyIncrementCode() {
        insertCust(9101, "AR开票客户");
        insertProject(9104, "PRJ-F4", "录入项目", 1, 9101L);

        String body = post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-F4",
                "amount", 150000, "invoice", "25********11", "due", "2026-12-20", "remark", "演示备注"));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(body).read("$.data");
        assertThat(ar).containsEntry("state", "已录入").containsEntry("dunning", 0)
                .containsEntry("due", "2026-12-20").containsEntry("invoice", "25********11")
                .containsEntry("remark", "演示备注").containsEntry("gotAt", "");
        String monthPrefix = arPrefix();
        assertThat((String) ar.get("id")).isEqualTo(monthPrefix + "01");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) ar.get("logs");
        assertThat(logs.get(0)).containsEntry("what", "AR 手动录入");
        // 月内递增: 第二笔 → NN=02
        String second = post("/api/ar/manual-entry", Map.of("customer", "9101", "proj", "PRJ-F4",
                "amount", 1, "invoice", "", "due", "", "remark", ""));
        assertThat(JsonPath.parse(second).read("$.data.id", String.class)).isEqualTo(monthPrefix + "02");
    }

    @Test
    @SuppressWarnings("unchecked")
    void dunningIncrementsCountAndAppendsTrace() {
        insertCust(9101, "AR开票客户");
        insertReceivable(9303, "AR-2603-01", 9101, "AR开票客户", null, "236000", 1, null, null, null);

        String body = post("/api/ar/dunning",
                Map.of("id", "AR-2603-01", "way", "电话", "note", "答应月底付款"));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(body).read("$.data");
        assertThat(ar).containsEntry("dunning", 1);
        List<Map<String, Object>> dunLogs = (List<Map<String, Object>>) ar.get("dunLogs");
        assertThat(dunLogs).hasSize(1);
        assertThat(dunLogs.get(0)).containsEntry("way", "电话").containsEntry("note", "答应月底付款")
                .containsEntry("who", SMOKE_NAME);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) ar.get("logs");
        assertThat(logs.get(0)).containsEntry("what", "记录催收 · 电话");
    }

    @Test
    @SuppressWarnings("unchecked")
    void uploadSettleAppendsFilesCumulatively() {
        insertCust(9101, "AR开票客户");
        insertReceivable(9304, "AR-2604-01", 9101, "AR开票客户", null, "540000", 1, null, null, null);

        String body = post("/api/ar/upload-settle", Map.of("id", "AR-2604-01", "files",
                List.of(Map.of("name", "结算单7月.pdf", "size", 102400),
                        Map.of("name", "结算单8月.pdf", "size", 204800))));
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> ar = JsonPath.parse(body).read("$.data");
        List<Map<String, Object>> files = (List<Map<String, Object>>) ar.get("settleFiles");
        assertThat(files).hasSize(2);
        assertThat(files.get(0)).containsEntry("name", "结算单7月.pdf").containsEntry("size", 102400);
        List<Map<String, Object>> logs = (List<Map<String, Object>>) ar.get("logs");
        assertThat(logs.get(0)).containsEntry("what", "上传客户结算单 2 个");
        // 追加语义: 再传 1 个累计 3
        String again = post("/api/ar/upload-settle", Map.of("id", "AR-2604-01", "files",
                List.of(Map.of("name", "结算单9月.pdf", "size", 1))));
        List<Map<String, Object>> merged = (List<Map<String, Object>>)
                JsonPath.parse(again).read("$.data.settleFiles");
        assertThat(merged).hasSize(3);
    }

    /** /upload-settle 带 E5 落盘相对路径 → 原样入 sys_field_data 载体并直出; 不给则归一空串 */
    @Test
    @SuppressWarnings("unchecked")
    void uploadSettleCarriesUploadedFilePath() {
        insertCust(9101, "AR开票客户");
        insertReceivable(9304, "AR-2604-01", 9101, "AR开票客户", null, "540000", 1, null, null, null);
        String body = post("/api/ar/upload-settle", Map.of("id", "AR-2604-01", "files", List.of(
                Map.of("name", "结算单.pdf", "size", 102400, "path", "ar/202609/aabbccddeeff_结算单.pdf"),
                Map.of("name", "历史元数据.pdf", "size", 204800))));
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> files = (List<Map<String, Object>>)
                JsonPath.parse(body).read("$.data.settleFiles");
        assertThat(files).hasSize(2);
        assertThat(files.get(0)).containsEntry("path", "ar/202609/aabbccddeeff_结算单.pdf");
        assertThat(files.get(1)).containsEntry("path", "");
    }

    /** 开票登记必填体 (ticket 04: 真实票号/票面日期/开票主体; 其余票面字段可推导/补齐) */
    private static java.util.Map<String, Object> launchBody(String proj, String invoiceNo,
            String issuedOn, String amount) {
        java.util.Map<String, Object> body = new java.util.LinkedHashMap<>();
        body.put("customer", "9101");
        body.put("proj", proj);
        body.put("invoiceNo", invoiceNo);
        body.put("issuedOn", issuedOn);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        body.put("sellerName", "测试开票主体有限公司");
        return body;
    }
}
