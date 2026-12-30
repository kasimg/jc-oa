package com.jc.oa;

import java.io.ByteArrayInputStream;
import java.util.List;
import java.util.Map;
import org.apache.poi.xwpf.usermodel.XWPFDocument;
import org.apache.poi.xwpf.usermodel.XWPFTableRow;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价配置新逻辑下游全链验收 (2026-12-16, 依据 docs/任务计划-计价全链测试-2026-12-16.md §3.1):
 * 平铺项目计价 (V306) → 供应商计价配置 (comboId 挂载/改价) → 结算申请 (comboId 键) →
 * 结算单 (成单 + 纸面行) → 结算后结构锁 (PRJ-0044 由 combination_row_id 命中)。
 * 一步一 helper (checkstyle MethodLength 40 上限倒逼), 状态走字段串场。
 */
public class PricingChainTest extends PricingChainSupport {

    private String applyId;
    private String billId;

    @Test
    void flatPricingFlowsThroughSupplierSettlementAndBill() throws Exception {
        createFlatProject();
        mountSupplierPricing();
        projectRepricingKeepsComboAndMount();
        settleThroughBill();
        settleLocksComboByCombinationRowId();
    }

    private void createFlatProject() {
        name = "计价链项目" + sfx;
        s1 = "链标" + sfx;
        s2 = "链检" + sfx;
        s3 = "链复" + sfx;
        csA = saveStage("链客户A" + sfx, List.of(s1, s2));
        csB = saveStage("链客户B" + sfx, List.of(s3));
        String created = createFlat(name, List.of(csA, csB), List.of(rowA(6, 0, 4, 0), rowB()));
        assertThat(code(created)).as(created).isEqualTo("OK");
        projCode = read(created, "$.data.id", String.class);
        comboA1 = read(created, "$.data.pricingRows[0].stages[0].comboId", String.class);
        comboA2 = read(created, "$.data.pricingRows[0].stages[1].comboId", String.class);
        comboB = read(created, "$.data.pricingRows[1].stages[0].comboId", String.class);
        assertThat(list(created, "$.data.stages")).containsExactly(s1, s2, s3);
        assertThat(list(created, "$.data.customerStageIds")).containsExactly(csA, csB);
        assertThat(list(created, "$.data.pricingRows")).hasSize(2);
        assertThat(list(created, "$.data.pricingRows[0].stages")).hasSize(2);
        assertThat(list(created, "$.data.pricingRows[1].stages")).hasSize(1);
        assertThat(read(created, "$.data.pricingRows[0].est", Number.class).intValue()).isEqualTo(100);
        assertThat(read(created, "$.data.pricingRows[1].est", Number.class).intValue()).isEqualTo(50);
        assertThat(read(created, "$.data.pricingRows[0].people", Number.class).intValue()).isEqualTo(12);
        assertThat(read(created, "$.data.pricingRows[1].people", Number.class).intValue()).isEqualTo(3);
        assertThat(read(created, "$.data.ar", String.class)).isEqualTo("10");
        assertThat(list(created, "$.data.pricing")).hasSize(3);
        assertThat(read(created, "$.data.pricing[0].people", Number.class).intValue()).isEqualTo(12);
    }

    private void mountSupplierPricing() {
        String mounted = post("/api/project/party-add", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item(comboA1, s1, 2.5), item(comboA2, s2, 1.5))));
        assertThat(code(mounted)).as(mounted).isEqualTo("OK");
        assertThat(read(mounted, "$.data.parties[0].items[0].comboId", String.class)).isEqualTo(comboA1);
        assertThat(list(mounted, "$.data.parties[0].items[0].ranges")).hasSize(1);
        assertThat(read(mounted, "$.data.parties[0].items[0].ranges[0].note", String.class))
                .isEqualTo("新增供应商时建立的起始区间");
        String badSave = post("/api/project/pricing-save", Map.of("id", projCode, "sup", "S-9101",
                "items", List.of(item("999999999", s1, 1))));
        assertThat(code(badSave)).isEqualTo("PRJ-0024");
        String saved = post("/api/project/pricing-save", Map.of("id", projCode, "sup", "S-9101",
                "reason", "供应商调价",
                "items", List.of(item(comboA1, s1, 3), item(comboA2, s2, 2))));
        assertThat(code(saved)).as(saved).isEqualTo("OK");
        assertThat(list(saved, "$.data.parties[0].items[0].ranges")).isEmpty();
        assertThat(read(saved, "$.data.parties[0].items[0].ap", String.class)).isEqualTo("3");
        assertThat(read(saved, "$.data.parties[0].items[0].comboId", String.class)).isEqualTo(comboA1);
    }

    private void projectRepricingKeepsComboAndMount() {
        String updated = updateFlat(projCode, name, List.of(csA, csB), List.of(rowA(7, 0, 4, 0), rowB()));
        assertThat(code(updated)).as(updated).isEqualTo("OK");
        assertThat(read(updated, "$.data.pricingRows[0].stages[0].comboId", String.class)).isEqualTo(comboA1);
        assertThat(read(updated, "$.data.pricingRows[0].stages[0].ap", String.class))
                .isEqualTo("7");
        assertThat(list(updated, "$.data.parties[0].items")).hasSize(2);
        assertThat(read(updated, "$.data.parties[0].items[0].ap", String.class)).isEqualTo("3");
    }

    private void settleThroughBill() throws Exception {
        String blocked = post("/api/settle/create", applyBody(line(comboB, "文本情感", "张", s3, 10, 5)));
        assertThat(code(blocked)).isEqualTo("STL-0025");
        assertThat(message(blocked)).isEqualTo("「" + comboB + "」的计价组合不在该供应商的项目计价里");
        String applied = post("/api/settle/create", applyBody(line(comboA2, "语音转写", "条", s2, 10, 2)));
        assertThat(code(applied)).as(applied).isEqualTo("OK");
        applyId = read(applied, "$.data.id", String.class);
        assertThat(read(applied, "$.data.lines[0].comboId", String.class)).isEqualTo(comboA2);
        assertThat(read(applied, "$.data.lines[0].amount", String.class)).isEqualTo("20.00");
        assertThat(jdbc.queryForObject("select combination_row_id from settle_apply_line where apply_id = "
                + "(select id from settle_apply where code = ?)", Long.class, applyId))
                .isEqualTo(Long.valueOf(comboA2));
        for (int i = 0; i < 4; i++) {
            assertThat(code(post("/api/settle/pass", Map.of("id", applyId)))).isEqualTo("OK");
        }
        assertThat(applyRow(applyId)).containsEntry("state", "已结算");
        String issued = post("/api/settle/bill-generate", Map.of("sup", "S-9101", "acct", "4402****9101"));
        assertThat(code(issued)).as(issued).isEqualTo("OK");
        assertThat(read(issued, "$.data.created[0].amount", String.class)).isEqualTo("20.00");
        assertThat(read(issued, "$.data.created[0].applies", List.class)).containsExactly(applyId);
        billId = read(issued, "$.data.created[0].id", String.class);
        assertThat(billRow(billId)).containsEntry("state", "待财务审批");
        assertThat(docCells(billId)).containsExactly("1", name, s2, "语音转写", "条", "加急",
                "链路备注", "10", "2", "20.00");
    }

    private void settleLocksComboByCombinationRowId() {
        String unmount = post("/api/project/pricing-save",
                Map.of("id", projCode, "sup", "S-9101", "items", List.of(), "reason", "取消挂载"));
        assertThat(code(unmount)).as(unmount).isEqualTo("OK");
        String dropA = updateFlat(projCode, name, List.of(csA, csB), List.of(rowB()));
        assertThat(code(dropA)).as(dropA).isEqualTo("PRJ-0044");
        assertThat(message(dropA)).contains("审批中或已结算");
        String keep = updateFlat(projCode, name, List.of(csA, csB), List.of(rowA(7, 0, 4, 0), rowB()));
        assertThat(code(keep)).as(keep).isEqualTo("OK");
    }

    private List<String> docCells(String id) throws Exception {
        ResponseEntity<byte[]> resp = rest.exchange("/api/settle/bill-doc?id=" + id, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(cookie)), byte[].class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        try (XWPFDocument doc = new XWPFDocument(new ByteArrayInputStream(resp.getBody()))) {
            XWPFTableRow row = doc.getTables().get(0).getRow(1);
            return row.getTableCells().stream().map(c -> c.getText()).toList();
        }
    }
}
