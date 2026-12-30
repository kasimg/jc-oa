package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ADR 0020 供应商多框架协议集成测试（门户独占维护、增删改查、上限与窗口冲突）。
 * 未付清单据保护与旧工单兼容见 {@link SupplierAgreementProtectionTest}。
 */
public class SupplierAgreementTest extends SupplierTestSupport {

    private static final AtomicInteger SEQ = new AtomicInteger();

    @BeforeEach
    void initPortalRole() {
        seedSupplierSelfEdit();
    }

    @Test
    void mainSiteSaveAndInternalChangeSubmitRejectAgreementMutations() {
        int n = SEQ.incrementAndGet();
        Map<String, Object> inv = invite("协议闸甲" + n);
        String sid = (String) inv.get("id");
        long supId = Long.parseLong(sid.substring(2));
        insertFrameworkAgreement(supId, "AG-KEEP-" + n);

        Map<String, Object> withList = profileBody(sid, "协议闸甲" + n);
        withList.put("agreements", List.of(agreement(null, "AG-NEW-" + n, "2025-01-01", "", true)));
        assertThat(code(post("/api/supplier/save", withList))).isEqualTo("SUP-0037");
        Map<String, Object> withNo = profileBody(sid, "协议闸甲" + n);
        withNo.put("agreementNo", "AG-OLD-" + n);
        assertThat(code(post("/api/supplier/save", withNo))).isEqualTo("SUP-0037");
        Map<String, Object> withDate = profileBody(sid, "协议闸甲" + n);
        withDate.put("agreementSignedOn", "2025-01-01");
        assertThat(code(post("/api/supplier/save", withDate))).isEqualTo("SUP-0037");

        Map<String, Object> other = profileBody(sid, "协议闸甲改名" + n);
        other.put("cat", "语音标注");
        assertThat(code(post("/api/supplier/save", other))).isEqualTo("OK");
        assertThat(agreementsOf(supId)).containsExactly("AG-KEEP-" + n);
        assertThat(code(post("/api/supplier/change-submit", withList))).isEqualTo("SUP-0037");
    }

    @Test
    void portalMaintainsMultipleAgreementsAndCascadesDefault() {
        int n = SEQ.incrementAndGet();
        PortalSup sup = createActivatedSupplier("多协议档" + n);
        String no1 = "AG-M1-" + n;
        String no2 = "AG-M2-" + n;

        submitAndConfirm(sup, List.of(
                agreement(null, no1, "2025-01-10", "主力框架", false),
                agreement(null, no2, "2025-02-20", "备用框架", false)), true);
        List<Map<String, Object>> rows = rowAgreements(sup.sid);
        assertThat(rows).hasSize(2);
        assertThat(rows.get(0)).containsEntry("agreementNo", no1).containsEntry("def", true);
        assertThat(supplierRow(sup.sid)).containsEntry("agreementNo", no1)
                .containsEntry("agreementSignedOn", "2025-01-10");

        Long id1 = Long.parseLong(String.valueOf(rows.get(0).get("id")));
        Long id2 = Long.parseLong(String.valueOf(rows.get(1).get("id")));
        submitAndConfirm(sup, List.of(
                agreement(id1, no2, "2025-01-10", "主力框架", false),
                agreement(id2, no1, "2025-02-20", "已切默认", true)), false);
        assertThat(supplierRow(sup.sid)).containsEntry("agreementNo", no1)
                .containsEntry("agreementSignedOn", "2025-02-20");

        submitAndConfirm(sup, List.of(agreement(id1, no2, "2025-01-10", "主力框架", false)), false);
        assertThat(rowAgreements(sup.sid)).singleElement()
                .satisfies(r -> assertThat(r).containsEntry("agreementNo", no2).containsEntry("def", true));
    }

    @Test
    void enforcesTwentyAgreementLimit() {
        int n = SEQ.incrementAndGet();
        PortalSup sup = createActivatedSupplier("协议上限" + n);
        List<Map<String, Object>> twentyOne = new ArrayList<>();
        for (int i = 0; i < 21; i++) {
            twentyOne.add(agreement(null, "AG-CAP-" + n + "-" + i, "2025-01-01", "", i == 0));
        }
        assertThat(submitCode(sup, twentyOne)).isEqualTo("SUP-0038");
    }

    @Test
    void rejectsDuplicatesFutureDateAndIncompleteEntries() {
        int n = SEQ.incrementAndGet();
        PortalSup a = createActivatedSupplier("协议校验甲" + n);
        PortalSup b = createActivatedSupplier("协议校验乙" + n);
        String taken = "AG-TAKEN-" + n;
        insertFrameworkAgreement(b.id, taken);

        assertThat(submitCode(a, List.of(agreement(null, "  " + taken + "  ", "2025-01-01", "", true))))
                .isEqualTo("SUP-0023");
        assertThat(submitCode(a, List.of(
                agreement(null, "AG-S-" + n, "2025-01-01", "", true),
                agreement(null, "AG-S-" + n, "2025-01-02", "", false))))
                .isEqualTo("SUP-0023");
        assertThat(submitCode(a, List.of(agreement(null, "AG-F-" + n,
                OaTime.DATE.format(OaTime.today().plusDays(1)), "", true))))
                .isEqualTo("SUP-0024");
        assertThat(submitCode(a, List.of(agreement(null, "AG-INC-" + n, "", "", false))))
                .isEqualTo("SUP-0039");
    }

    @Test
    void confirmRechecksWindowConflictWithSup0042() {
        int n = SEQ.incrementAndGet();
        PortalSup a = createActivatedSupplier("协议窗口甲" + n);
        PortalSup b = createActivatedSupplier("协议窗口乙" + n);
        String raceNo = "AG-RACE-" + n;
        assertThat(submitCode(a, List.of(agreement(null, raceNo, "2025-03-01", "", true)))).isEqualTo("OK");
        String raceReq = pendingReq(a.sid);
        jdbc.update("""
                insert into sup_framework_agreement (supplier_id, agreement_no, signed_on, is_default)
                values (?, ?, DATE '2025-01-01', false)
                """, b.id, raceNo);
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", a.sid, "req", raceReq, "action", "confirm")))).isEqualTo("SUP-0042");
        assertThat(agreementsOf(a.id)).isEmpty();
        assertThat(pendingReq(a.sid)).isEqualTo(raceReq);
    }

    private String submitCode(PortalSup sup, List<Map<String, Object>> agreements) {
        Map<String, Object> body = profileBody(sup.sid, sup.name);
        body.put("agreements", agreements);
        return code(postAs(sup.session, "/api/supplier/change-submit", body));
    }

    private void submitAndConfirm(PortalSup sup, List<Map<String, Object>> agreements, boolean assertPendingEmpty) {
        assertThat(submitCode(sup, agreements)).isEqualTo("OK");
        if (assertPendingEmpty) {
            assertThat(agreementsOf(sup.id)).isEmpty();
        }
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sup.sid, "req", pendingReq(sup.sid), "action", "confirm")))).isEqualTo("OK");
    }

    private PortalSup createActivatedSupplier(String name) {
        Map<String, Object> inv = invite(name);
        String sid = (String) inv.get("id");
        long id = Long.parseLong(sid.substring(2));
        ResponseEntity<String> resp = rest.postForEntity("/api/portal/activate",
                Map.of("token", inv.get("token"), "password", "Portal123"), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(code(resp.getBody())).isEqualTo("OK");
        return new PortalSup(id, sid, name, sessionCookie(resp.getHeaders()));
    }

    private List<String> agreementsOf(long supId) {
        return jdbc.queryForList(
                "select agreement_no from sup_framework_agreement where supplier_id = ? order by id",
                String.class, supId);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> rowAgreements(String sid) {
        return (List<Map<String, Object>>) supplierRow(sid).get("agreements");
    }

    @SuppressWarnings("unchecked")
    private String pendingReq(String sid) {
        List<Map<String, Object>> reqs = (List<Map<String, Object>>) supplierRow(sid).get("changeReqs");
        return reqs.stream().filter(r -> "待商务确认".equals(r.get("state")))
                .map(r -> String.valueOf(r.get("id"))).findFirst().orElseThrow();
    }

    static Map<String, Object> agreement(Long id, String no, String signedOn, String remark, boolean def) {
        Map<String, Object> map = new LinkedHashMap<>();
        if (id != null) {
            map.put("id", id);
        }
        map.put("agreementNo", no);
        map.put("signedOn", signedOn);
        map.put("remark", remark);
        map.put("def", def);
        return map;
    }

    private record PortalSup(long id, String sid, String name, String session) {
    }
}
