package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算申请发起附件集成测试 (V309): create / create-batch / 草稿带附件落库回读七键
 * {id,name,size,type,path,at,by} 同形、缺省 null 落 []、重提非 null 覆盖 / null 不动、
 * 超 ATTACH_MAX 或 path 空白拒 STL-0005。
 */
public class SettleApplyAttachTest extends SettleTestSupport {

    @BeforeEach
    void seedParty() {
        insertSup(9101, "附测供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "附测供应商乙", "李四", "4402****9102");
        insertProject(9101, "PRJ-AT", "附测项目");
        insertSupItem(9101, 9101, "内容审核", "条", "");
        insertSupItem(9101, 9102, "内容审核", "条", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void createWithAttachmentsLandsSevenKeysAndReadsBack() {
        String body = post("/api/settle/create",
                body("S-9101", false, List.of(attach("a1", "a.pdf", 1024L, "application/pdf",
                        "settle/202612/aaa111bbb222_a.pdf"),
                        attach("b1", "b.docx", 2048L, "application/msword",
                                "settle/202612/ccc333ddd444_b.docx"))));
        assertThat(code(body)).isEqualTo("OK");
        List<Map<String, Object>> created = JsonPath.parse(body).read("$.data.attachments");
        assertSevenKeys(created, 2);
        List<Map<String, Object>> stored =
                (List<Map<String, Object>>) applyRow(JsonPath.read(body, "$.data.id")).get("attachments");
        assertSevenKeys(stored, 2);
        assertThat(stored.get(0)).containsEntry("id", "a1").containsEntry("name", "a.pdf")
                .containsEntry("type", "application/pdf")
                .containsEntry("path", "settle/202612/aaa111bbb222_a.pdf");
        assertThat(((Number) stored.get(0).get("size")).longValue()).isEqualTo(1024L);
    }

    @Test
    @SuppressWarnings("unchecked")
    void createBatchSharesSameAttachmentsPerItem() {
        List<Map<String, Object>> shared = List.of(
                attach("a1", "a.pdf", 1024L, "application/pdf", "settle/202612/aaa111bbb222_a.pdf"),
                attach("b1", "b.docx", 2048L, "application/msword", "settle/202612/ccc333ddd444_b.docx"));
        String out = post("/api/settle/create-batch", Map.of("items", List.of(
                body("S-9101", false, shared), body("S-9102", false, shared))));
        assertThat(code(out)).isEqualTo("OK");
        List<Map<String, Object>> rows = (List<Map<String, Object>>) JsonPath.parse(out).read("$.data");
        assertThat(rows).hasSize(2);
        for (Map<String, Object> row : rows) {
            List<Map<String, Object>> atts =
                    (List<Map<String, Object>>) applyRow((String) row.get("id")).get("attachments");
            assertSevenKeys(atts, 2);
            assertThat(atts).extracting(a -> a.get("id")).containsExactly("a1", "b1");
        }
    }

    @Test
    @SuppressWarnings("unchecked")
    void draftWithAndWithoutAttachmentsAndNullDefaultsToEmpty() {
        String draft = post("/api/settle/create", body("S-9101", true,
                List.of(attach("d1", "d.pdf", 512L, "application/pdf",
                        "settle/202612/eee555fff666_d.pdf"))));
        assertThat(code(draft)).isEqualTo("OK");
        Map<String, Object> draftRow = applyRow(JsonPath.read(draft, "$.data.id"));
        assertThat(draftRow).containsEntry("state", "草稿");
        assertSevenKeys((List<Map<String, Object>>) draftRow.get("attachments"), 1);

        // 缺省 attachments 键 + 显式 null 均落库 [] 回读 []
        Map<String, Object> absent = new HashMap<>(body("S-9101", true, List.of()));
        absent.remove("attachments");
        String noKey = post("/api/settle/create", absent);
        assertThat(code(noKey)).isEqualTo("OK");
        String noKeyCode = JsonPath.read(noKey, "$.data.id");
        assertThat((List<Object>) applyRow(noKeyCode).get("attachments")).isEmpty();
        assertThat(jdbc.queryForObject("select attach_files::text from settle_apply where code = ?",
                String.class, noKeyCode)).isEqualTo("[]");

        Map<String, Object> nullAtt = new HashMap<>(body("S-9101", true, List.of()));
        nullAtt.put("attachments", null);
        assertThat(code(post("/api/settle/create", nullAtt))).isEqualTo("OK");
        // 历史行 (attach_files 默认 []) 读侧 []
        insertApply(9301, "SA-AT-OLD", 9101, "附测供应商甲", 9101, "2026-11", 0, 1,
                "镇江嘉创", 3, "100");
        assertThat((List<Object>) applyRow("SA-AT-OLD").get("attachments")).isEmpty();
    }

    @Test
    @SuppressWarnings("unchecked")
    void resubmitOverwritesAttachmentsOrKeepsWhenNull() {
        String created = post("/api/settle/create",
                body("S-9101", false, List.of(
                        attach("a1", "a.pdf", 1024L, "application/pdf", "settle/202612/aaa111bbb222_a.pdf"),
                        attach("b1", "b.docx", 2048L, "application/msword",
                                "settle/202612/ccc333ddd444_b.docx"))));
        String id = JsonPath.read(created, "$.data.id");
        assertThat(code(post("/api/settle/reject", Map.of("id", id, "note", "退回改附件"))))
                .isEqualTo("OK");
        // 非 null 覆盖落库
        String overwritten = post("/api/settle/resubmit", Map.of("id", id, "attachments",
                List.of(attach("c1", "c.png", 300L, "image/png", "settle/202612/ggg777hhh888_c.png"))));
        assertThat(code(overwritten)).isEqualTo("OK");
        List<Map<String, Object>> after =
                (List<Map<String, Object>>) applyRow(id).get("attachments");
        assertSevenKeys(after, 1);
        assertThat(after.get(0)).containsEntry("id", "c1").containsEntry("path",
                "settle/202612/ggg777hhh888_c.png");
        // 缺省 attachments (null) → 原附件不动
        assertThat(code(post("/api/settle/reject", Map.of("id", id, "note", "再退"))))
                .isEqualTo("OK");
        String resubmit = post("/api/settle/resubmit", Map.of("id", id));
        assertThat(code(resubmit)).isEqualTo("OK");
        assertThat((List<Map<String, Object>>) applyRow(id).get("attachments"))
                .isEqualTo(after);
    }

    @Test
    void rejectsOverMaxAndBlankPathWithFormInvalid() {
        assertThat(code(post("/api/settle/create", body("S-9101", false, attaches(6, "x")))))
                .isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/create", body("S-9101", false,
                List.of(attach("a1", "a.pdf", 1L, "application/pdf", "   "))))))
                .isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/create", body("S-9101", false,
                List.of(attach("a1", "a.pdf", 1L, "application/pdf", ""))))))
                .isEqualTo("STL-0005");
        // resubmit 同样拒, 状态留在已回退
        String created = post("/api/settle/create", body("S-9101", false, List.of()));
        String id = JsonPath.read(created, "$.data.id");
        post("/api/settle/reject", Map.of("id", id, "note", "退回"));
        assertThat(code(post("/api/settle/resubmit",
                Map.of("id", id, "attachments", attaches(6, "r"))))).isEqualTo("STL-0005");
        assertThat(code(post("/api/settle/resubmit", Map.of("id", id, "attachments",
                List.of(attach("a1", "a.pdf", 1L, "application/pdf", " ")))))).isEqualTo("STL-0005");
        assertThat(applyRow(id)).containsEntry("state", "已回退");
    }

    // ---------- 夹具 ----------

    private List<Map<String, Object>> attaches(int n, String prefix) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            out.add(attach(prefix + i, prefix + i + ".pdf", 10L, "application/pdf",
                    "settle/202612/k" + i + ".pdf"));
        }
        return out;
    }

    private Map<String, Object> attach(String id, String name, Long size, String type, String path) {
        Map<String, Object> item = new HashMap<>();
        item.put("id", id);
        item.put("name", name);
        item.put("size", size);
        item.put("type", type);
        item.put("path", path);
        return item;
    }

    private Map<String, Object> body(String sup, boolean draft, List<Map<String, Object>> attachments) {
        Map<String, Object> body = new HashMap<>();
        body.put("proj", "PRJ-AT");
        body.put("sup", sup);
        body.put("month", "2026-12");
        body.put("payMonth", "2027-01");
        body.put("payer", "镇江嘉创");
        body.put("way", "月末全付");
        body.put("note", "");
        body.put("lines", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 10,
                "price", 1, "amount", "", "bonus", 0, "note", "")));
        body.put("asDraft", draft);
        body.put("attachments", attachments);
        return body;
    }

    private void assertSevenKeys(List<Map<String, Object>> items, int size) {
        assertThat(items).hasSize(size);
        for (Map<String, Object> item : items) {
            assertThat(item.keySet()).containsExactlyInAnyOrder(
                    "id", "name", "size", "type", "path", "at", "by");
            assertThat((String) item.get("at")).matches("\\d{4}-\\d{2}-\\d{2} \\d{2}:\\d{2}:\\d{2}");
            assertThat(item).containsEntry("by", SMOKE_NAME);
        }
    }
}
