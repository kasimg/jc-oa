package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算单材料轮次归档集成测试: 财务驳回即归档当轮材料并清空单上列表与份数;
 * 重传是干净一轮; 归档序号与驳回留痕轮次连续; 首次上传行为不变。
 */
class SettleBillRoundArchiveTest extends SettleChainSupport {

    private static final String STAMPS_JSON = """
            [{"id":"stamp-SB-2612-RA1-1","name":"旧章1.pdf","size":100,"type":"application/pdf",
              "path":"p/s1.pdf","at":"2026-12-01 10:00","by":"张三"},
             {"id":"stamp-SB-2612-RA1-2","name":"旧章2.pdf","size":200,"type":"application/pdf",
              "path":"p/s2.pdf","at":"2026-12-01 10:01","by":"张三"}]
            """;
    private static final String INVS_JSON = """
            [{"id":"inv-SB-2612-RA1-1","name":"旧票1.pdf","size":300,"type":"application/pdf",
              "path":"p/i1.pdf","at":"2026-12-01 10:00","by":"张三"},
             {"id":"inv-SB-2612-RA1-2","name":"旧票2.pdf","size":400,"type":"application/pdf",
              "path":"p/i2.pdf","at":"2026-12-01 10:01","by":"张三"}]
            """;

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "归档供应商", "张三", "4402****9101");
        insertProject(9101, "PRJ-RA", "归档项目");
    }

    @Test
    void rejectArchivesRoundClearsMaterialsAndSecondRoundIsClean() {
        seedPendingBill();
        Map<String, Object> row1 = data(post("/api/settle/bill-finance-confirm",
                Map.of("id", "SB-2612-RA1", "pass", false, "note", "材料不清")));
        assertFirstReject(row1);
        Map<String, Object> up = data(post("/api/settle/bill-upload",
                Map.of("id", "SB-2612-RA1", "files", realFiles())));
        assertSecondUpload(up);
        Map<String, Object> row2 = data(post("/api/settle/bill-finance-confirm",
                Map.of("id", "SB-2612-RA1", "pass", false, "note", "还是不清")));
        assertSecondReject(row2);
        Map<String, Object> up2 = data(post("/api/settle/bill-upload",
                Map.of("id", "SB-2612-RA1", "files", realFiles())));
        assertThat(up2).containsEntry("state", "待财务确认").containsEntry("ver", 3);
    }

    @SuppressWarnings("unchecked")
    private void assertFirstReject(Map<String, Object> row) {
        assertThat(row).containsEntry("state", "已驳回").containsEntry("ver", 1)
                .containsEntry("rejectNote", "材料不清");
        assertThat((List<Object>) row.get("stampFiles")).isEmpty();
        assertThat((List<Object>) row.get("invFiles")).isEmpty();
        assertCounts(9501, 0);
        List<Map<String, Object>> rounds = (List<Map<String, Object>>) row.get("rounds");
        assertThat(rounds).singleElement().satisfies(r -> assertThat(r)
                .containsEntry("ver", 1).containsEntry("result", "已驳回").containsEntry("note", "材料不清")
                .containsEntry("by", SMOKE_NAME));
        Map<String, Object> round = rounds.get(0);
        assertThat(round.get("at")).asString().isNotBlank();
        assertThat((List<Map<String, Object>>) round.get("stampFiles")).hasSize(2);
        assertThat(((List<Map<String, Object>>) round.get("stampFiles")).get(0))
                .containsEntry("name", "旧章1.pdf");
        assertThat((List<Map<String, Object>>) round.get("invFiles")).first()
                .satisfies(f -> assertThat(f).containsEntry("name", "旧票1.pdf"));
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("act", "财务驳回")
                .containsEntry("detail", "材料不清（第 1 轮材料已归档）");
    }

    @SuppressWarnings("unchecked")
    private void assertSecondUpload(Map<String, Object> up) {
        assertThat(up).containsEntry("state", "待财务确认").containsEntry("ver", 2);
        assertCounts(9501, 1);
        List<Map<String, Object>> stamps = (List<Map<String, Object>>) up.get("stampFiles");
        assertThat(stamps).singleElement().satisfies(f -> assertThat(f)
                .containsEntry("id", "stamp-SB-2612-RA1-1").containsEntry("name", "盖章.pdf"));
        assertThat((List<Map<String, Object>>) up.get("invFiles")).singleElement()
                .satisfies(f -> assertThat(f).containsEntry("name", "专票.pdf"));
        assertThat((List<Object>) up.get("rounds")).hasSize(1);
    }

    @SuppressWarnings("unchecked")
    private void assertSecondReject(Map<String, Object> row) {
        assertThat(row).containsEntry("state", "已驳回").containsEntry("ver", 2);
        assertCounts(9501, 0);
        List<Map<String, Object>> rounds = (List<Map<String, Object>>) row.get("rounds");
        assertThat(rounds).hasSize(2);
        assertThat(rounds.get(1)).containsEntry("ver", 2).containsEntry("note", "还是不清");
        assertThat((List<Map<String, Object>>) rounds.get(1).get("stampFiles")).singleElement()
                .satisfies(f -> assertThat(f).containsEntry("name", "盖章.pdf"));
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(logs.size() - 1)).containsEntry("detail", "还是不清（第 2 轮材料已归档）");
        assertThat(logs.stream().filter(l -> "财务驳回".equals(l.get("act")))
                .map(l -> (String) l.get("detail")).toList())
                .containsExactly("材料不清（第 1 轮材料已归档）", "还是不清（第 2 轮材料已归档）");
    }

    private void seedPendingBill() {
        insertBill(9501, "SB-2612-RA1", 9101, "归档供应商", "2026-12", "1000", "1000", "0", 1, null, null);
        jdbc.update("update settle_bill set stamp_files = ?::jsonb, inv_files = ?::jsonb, "
                + "stamp_count = 2, invoice_count = 2 where id = 9501", STAMPS_JSON, INVS_JSON);
    }

    @Test
    @SuppressWarnings("unchecked")
    void firstUploadKeepsBehaviorAndRoundsEmpty() {
        insertBill(9501, "SB-2612-RA2", 9101, "归档供应商", "2026-12", "1000", "1000", "0", 0, null, null);
        String upload = post("/api/settle/bill-upload", Map.of("id", "SB-2612-RA2", "files", realFiles()));
        assertThat(code(upload)).isEqualTo("OK");
        Map<String, Object> up = data(upload);
        assertThat(up).containsEntry("state", "待财务确认").containsEntry("ver", 1);
        assertCounts(9501, 1);
        assertThat((List<Map<String, Object>>) up.get("stampFiles")).hasSize(1);
        assertThat((List<Map<String, Object>>) up.get("invFiles")).hasSize(1);
        assertThat((List<Object>) up.get("rounds")).isEmpty();
        assertThat(jdbc.queryForObject("select rounds::text from settle_bill where id = 9501", String.class))
                .isEqualTo("[]");
    }

    private void assertCounts(long billId, int expect) {
        Map<String, Object> counts = jdbc.queryForMap(
                "select stamp_count, invoice_count from settle_bill where id = ?", billId);
        assertThat(counts).containsEntry("stamp_count", expect).containsEntry("invoice_count", expect);
    }
}
