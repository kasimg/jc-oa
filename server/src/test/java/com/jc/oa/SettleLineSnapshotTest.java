package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * V307 结算明细队列/计价备注快照集成测试: 提交带 comboId → 服务端按组合行快照落列并读回;
 * legacy 无 comboId 行快照两列 NULL、读回空串 (不拦既有三键闸)。
 */
class SettleLineSnapshotTest extends SettleTestSupport {

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    @SuppressWarnings("unchecked")
    void createSnapshotsQueueAndPricingRemarkFromCombo() {
        fixtures();
        Long comboId = jdbc.queryForObject("""
                insert into prj_pricing (project_id, data_type, unit, stage, queue, remark)
                values (9199, '内容审核', '条', '标注', 'Q-09', '含质检返工') returning id
                """, Long.class);
        jdbc.update("""
                insert into prj_pricing (project_id, supplier_id, data_type, unit, stage, combination_row_id)
                values (9199, 9198, '内容审核', '条', '标注', ?)
                """, comboId);
        String body = post("/api/settle/create", Map.of(
                "proj", "PRJ-SNAP-1216", "sup", "S-9198", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("comboId", String.valueOf(comboId), "type", "内容审核",
                        "unit", "条", "stage", "标注", "qty", 10, "price", 1, "amount", "",
                        "bonus", 0, "note", "")),
                "asDraft", false));
        assertThat(code(body)).isEqualTo("OK");
        String applyCode = JsonPath.parse(body).read("$.data.id", String.class);
        Map<String, Object> line = ((List<Map<String, Object>>) linesOf(applyCode)).get(0);
        assertThat(line).containsEntry("queue", "Q-09").containsEntry("pricingRemark", "含质检返工");
        Map<String, Object> db = jdbc.queryForMap(
                "select queue, pricing_remark from settle_apply_line where apply_id = "
                        + "(select id from settle_apply where code = ?)", applyCode);
        assertThat(db).containsEntry("queue", "Q-09").containsEntry("pricing_remark", "含质检返工");
    }

    @Test
    @SuppressWarnings("unchecked")
    void legacyLineWithoutComboKeepsSnapshotColumnsEmpty() {
        fixtures();
        insertSupItem(9199, 9198, "语音转写", "条", "");
        String body = post("/api/settle/create", Map.of(
                "proj", "PRJ-SNAP-1216", "sup", "S-9198", "month", "2026-09", "payMonth", "2026-09",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 10, "price", 1,
                        "amount", "", "bonus", 0, "note", "")),
                "asDraft", false));
        assertThat(code(body)).isEqualTo("OK");
        String applyCode = JsonPath.parse(body).read("$.data.id", String.class);
        Map<String, Object> line = ((List<Map<String, Object>>) linesOf(applyCode)).get(0);
        assertThat(line).containsEntry("queue", "").containsEntry("pricingRemark", "");
        Integer filled = jdbc.queryForObject(
                "select count(*) from settle_apply_line where queue is not null "
                        + "or pricing_remark is not null", Integer.class);
        assertThat(filled).isZero();
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> linesOf(String applyCode) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleApplies");
        return rows.stream().filter(r -> applyCode.equals(r.get("id")))
                .map(r -> (List<Map<String, Object>>) r.get("lines"))
                .findFirst().orElse(List.of());
    }

    private void fixtures() {
        Integer n = jdbc.queryForObject(
                "select count(*) from prj_project where id = 9199", Integer.class);
        if (n != null && n > 0) {
            return;
        }
        insertSup(9198, "快照供应商", "张三", "4402****9198");
        insertProject(9199, "PRJ-SNAP-1216", "快照项目");
        insertSelfItem(9199, "内容审核", "条", "标注");
    }
}
