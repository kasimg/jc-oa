package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 框架协议号/签署日期 (V275) 集成测试: 号跨供应商唯一 (SUP-0023) 与签署日期非未来 (SUP-0024)
 * 三写入口齐判 —— /save、/change-submit 提交即拒、confirm 窗口期重查; 空串清空一致生效
 * (号落 NULL、日期落 NULL, 读侧回空串); diff 出「框架协议签署日期」有值→空行。
 */
public class SupplierAgreementTest extends SupplierTestSupport {

    @Test
    void saveRejectsDuplicateAgreementNoWithSup0023() {
        insertSupplier(950, "协议档甲", 0);
        insertSupplier(951, "协议档乙", 0);
        Map<String, Object> first = profileBody("S-0950", "协议档甲");
        first.put("agreementNo", "FA-SUP-950");
        assertThat(code(post("/api/supplier/save", first))).isEqualTo("OK");
        // trim 后同号即撞 (号入库前归一去空白), 他档不得占同一号
        Map<String, Object> dup = profileBody("S-0951", "协议档乙");
        dup.put("agreementNo", "  FA-SUP-950  ");
        assertThat(code(post("/api/supplier/save", dup))).isEqualTo("SUP-0023");
        assertThat(supplierRow("S-0951")).containsEntry("agreementNo", "");
    }

    @Test
    void saveRejectsFutureSignedOnWithSup0024() {
        insertSupplier(952, "协议档丙", 0);
        Map<String, Object> future = profileBody("S-0952", "协议档丙");
        future.put("agreementSignedOn", OaTime.DATE.format(OaTime.today().plusDays(1)));
        assertThat(code(post("/api/supplier/save", future))).isEqualTo("SUP-0024");
        // 今天合法 (非未来); 解析不出 → SUP-0018
        Map<String, Object> today = profileBody("S-0952", "协议档丙");
        String todayText = OaTime.DATE.format(OaTime.today());
        today.put("agreementSignedOn", todayText);
        Map<String, Object> row = read(post("/api/supplier/save", today), "$.data", Map.class);
        assertThat(row).containsEntry("agreementSignedOn", todayText);
        Map<String, Object> bad = profileBody("S-0952", "协议档丙");
        bad.put("agreementSignedOn", "2026/01/01");
        assertThat(code(post("/api/supplier/save", bad))).isEqualTo("SUP-0018");
    }

    @Test
    void blankValuesClearAgreementFields() {
        insertSupplier(953, "协议档丁", 0);
        Map<String, Object> withValues = profileBody("S-0953", "协议档丁");
        withValues.put("agreementNo", "FA-SUP-953");
        withValues.put("agreementSignedOn", "2026-01-15");
        Map<String, Object> saved = read(post("/api/supplier/save", withValues), "$.data", Map.class);
        assertThat(saved).containsEntry("agreementNo", "FA-SUP-953")
                .containsEntry("agreementSignedOn", "2026-01-15");
        // A10 清空: 空串 = 清空落 NULL (不是跳过), 读侧回空串
        Map<String, Object> cleared = profileBody("S-0953", "协议档丁");
        cleared.put("agreementNo", "");
        cleared.put("agreementSignedOn", "");
        Map<String, Object> row = read(post("/api/supplier/save", cleared), "$.data", Map.class);
        assertThat(row).containsEntry("agreementNo", "").containsEntry("agreementSignedOn", "");
        assertThat(jdbc.queryForObject("select agreement_no from sup_supplier where id = 953",
                String.class)).isNull();
        assertThat(jdbc.queryForObject("select cast(agreement_signed_on as text) from sup_supplier where id = 953",
                String.class)).isNull();
    }

    @Test
    void changeSubmitRejectsDuplicateAgreementNoWithoutPersistingReq() {
        insertSupplier(954, "协议档戊", 0);
        insertSupplier(955, "协议档己", 0);
        Map<String, Object> holder = profileBody("S-0955", "协议档己");
        holder.put("agreementNo", "FA-SUP-955");
        assertThat(code(post("/api/supplier/save", holder))).isEqualTo("OK");
        Map<String, Object> submit = profileBody("S-0954", "协议档戊");
        submit.put("agreementNo", "FA-SUP-955");
        assertThat(code(post("/api/supplier/change-submit", submit))).isEqualTo("SUP-0023");
        // 提交即拒 = 不落变更单, 主档不动
        assertThat((List<?>) supplierRow("S-0954").get("changeReqs")).isEmpty();
        assertThat(supplierRow("S-0954")).containsEntry("agreementNo", "");
    }

    @Test
    @SuppressWarnings("unchecked")
    void confirmRechecksAgreementNoToCloseWindow() {
        insertSupplier(956, "协议档庚", 0);
        insertSupplier(957, "协议档辛", 0);
        Map<String, Object> baseline = profileBody("S-0956", "协议档庚");
        baseline.put("agreementNo", "FA-SUP-956");
        assertThat(code(post("/api/supplier/save", baseline))).isEqualTo("OK");
        // 提交时号未被占, 单据正常落库
        Map<String, Object> change = profileBody("S-0956", "协议档庚");
        change.put("agreementNo", "FA-WINDOW-956");
        assertThat(code(post("/api/supplier/change-submit", change))).isEqualTo("OK");
        List<?> reqs = (List<?>) supplierRow("S-0956").get("changeReqs");
        String reqCode = (String) ((Map<?, ?>) reqs.get(0)).get("id");
        // 窗口期: 他档抢先拿到同号 (预检只看主档, 在途单据不占号)
        Map<String, Object> rival = profileBody("S-0957", "协议档辛");
        rival.put("agreementNo", "FA-WINDOW-956");
        assertThat(code(post("/api/supplier/save", rival))).isEqualTo("OK");
        // confirm 前沿最新库态重查 → 拒, 单据保持待确认、主档号未被覆盖
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", "S-0956", "req", reqCode, "action", "confirm")))).isEqualTo("SUP-0023");
        Map<String, Object> row = supplierRow("S-0956");
        assertThat(row).containsEntry("agreementNo", "FA-SUP-956");
        Map<String, Object> req = (Map<String, Object>) ((List<?>) row.get("changeReqs")).get(0);
        assertThat(req).containsEntry("state", "待商务确认");
    }

    @Test
    void changeSubmitEmitsSignedOnClearedDiffRow() {
        insertSupplier(958, "协议档壬", 0);
        Map<String, Object> baseline = profileBody("S-0958", "协议档壬");
        baseline.put("agreementSignedOn", "2026-01-15");
        assertThat(code(post("/api/supplier/save", baseline))).isEqualTo("OK");
        // 空串 = 清空: diff 有值 → "—", 该行随变更单下发
        Map<String, Object> cleared = profileBody("S-0958", "协议档壬");
        cleared.put("agreementSignedOn", "");
        String resp = post("/api/supplier/change-submit", cleared);
        assertThat(code(resp)).isEqualTo("OK");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> fields = read(resp, "$.data.changeReqs[0].fields", List.class);
        assertThat(fields).contains(Map.of("k", "agreementSignedOn",
                "label", "框架协议签署日期", "from", "2026-01-15", "to", "—"));
    }
}