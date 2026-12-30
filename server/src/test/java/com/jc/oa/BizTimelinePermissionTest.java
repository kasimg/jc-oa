package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.trail.dto.TrailActorInput;
import com.jc.oa.common.trail.dto.TrailChangesInput;
import com.jc.oa.common.trail.dto.TrailFieldChangeInput;
import com.jc.oa.common.trail.dto.TrailSnapshotInput;
import com.jc.oa.common.trail.dto.TrailStatusInput;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;

/**
 * 统一业务时间线权限与脱敏验收 (ticket 02):
 * 商务/财务按权限与范围读取; 仅执行侧权限的 PM 只见可见项目执行侧且无客户金额/快照/对账行;
 * 供应商只见本供应商 SUPPLIER 可见执行侧行, 内部字段/说明/客户金额一律不泄露。
 */
@Tag("data-safety") class BizTimelinePermissionTest extends BizTrailTestSupport {

    private static final String URL = "/api/bizTimeline";
    private static final String OTHER_SUP = "S-9102";
    private static final String SECRET_CUSTOMER_REASON = "客户金额更正说明";
    private static final String SECRET_SNAPSHOT_AMOUNT = "99980.00";
    private static final String SECRET_INTERNAL_NOTE = "内部备注勿泄";
    private static final String SECRET_SUPPLIER_REASON = "内部说明含敏感信息";

    @BeforeEach
    void seedPermissionRows() {
        long sup = insertSupplier(9101, "留痕供应商");
        insertProject(9102, "PRJ-P1", "PM项目", PM_NICK);
        insertProject(9103, "PRJ-P2", "别家项目", EXTRA_PM_NICK);
        String[] projects = {"PRJ-P1", "PRJ-P2"};
        String[] names = {"PM项目", "别家项目"};
        var customer = new com.jc.oa.common.trail.dto.TrailDocumentInput("customer_settlement", 9101L,
                "CS-P1", 1, projects[0], names[0], SUP_CODE, "留痕供应商");
        trailWrite.recordFieldChange(new TrailChangesInput(customer, LocalDate.of(2026, 11, 2), "CORRECT",
                TrailActorInput.user(7L, "张三"), SECRET_CUSTOMER_REASON,
                List.of(new TrailFieldChangeInput("amount", "金额", "100.00", "120.00"))));
        var recon = new com.jc.oa.common.trail.dto.TrailDocumentInput("reconcile_diff", 9201L,
                "RD-P1", 2, projects[0], names[0], SUP_CODE, "留痕供应商");
        trailWrite.recordConfirmSnapshot(new TrailSnapshotInput(recon, LocalDate.of(2026, 11, 3), "CONFIRM",
                TrailActorInput.user(9L, "财务王五"), "接受差异",
                new TrailSnapshotInput.Snapshot(List.of(), Map.of("code", "CS-P1"), Map.of("f", "P05"),
                        "R1", List.of(new TrailSnapshotInput.Amount("票面价税合计", "amount",
                                SECRET_SNAPSHOT_AMOUNT)), "20.00", "接受差异")));
        var internalExec = new com.jc.oa.common.trail.dto.TrailDocumentInput("settle_apply", 9301L,
                "SA-P1-INT", 1, projects[0], names[0], SUP_CODE, "留痕供应商");
        trailWrite.recordStatusChange(new TrailStatusInput(internalExec, LocalDate.of(2026, 11, 4), "PASS",
                TrailActorInput.user(8L, "李四"), "内部审批", "待商务审批", "已结算"));
        var supplierExec = new com.jc.oa.common.trail.dto.TrailDocumentInput("settle_apply", 9302L,
                "SA-P1-SUP", 1, projects[0], names[0], SUP_CODE, "留痕供应商").supplierVisible();
        trailWrite.recordFieldChange(new TrailChangesInput(supplierExec, LocalDate.of(2026, 11, 5), "CORRECT",
                TrailActorInput.user(9L, "财务王五"), SECRET_SUPPLIER_REASON,
                List.of(new TrailFieldChangeInput("amount", "金额", "1000.00", "1200.00"),
                        new TrailFieldChangeInput("remark", "备注", "旧备注", "新备注"),
                        new TrailFieldChangeInput("internal_remark", "内部备注", "旧内部", SECRET_INTERNAL_NOTE))));
        var supplierP2 = new com.jc.oa.common.trail.dto.TrailDocumentInput("settle_bill", 9401L,
                "SB-P2-SUP", 1, projects[1], names[1], SUP_CODE, "留痕供应商").supplierVisible();
        trailWrite.recordStatusChange(new TrailStatusInput(supplierP2, LocalDate.of(2026, 11, 6), "PASS",
                TrailActorInput.user(8L, "李四"), "", "待付款", "支付成功"));
        var otherSup = new com.jc.oa.common.trail.dto.TrailDocumentInput("settle_apply", 9303L,
                "SA-P1-OTHER", 1, projects[0], names[0], OTHER_SUP, "别家供应商").supplierVisible();
        trailWrite.recordStatusChange(new TrailStatusInput(otherSup, LocalDate.of(2026, 11, 7), "PASS",
                TrailActorInput.user(8L, "李四"), "", "待商务审批", "已结算"));
        assertThat(sup).isEqualTo(9101L);
    }

    @Test
    @DisplayName("商务/财务 (金额基线): 可见全部记录与完整金额/快照细节")
    void businessAndFinanceSeeAllRowsAndAmounts() {
        for (String session : List.of(bizCookie(), financeCookie())) {
            String body = getAs(session, URL);
            assertThat(code(body)).isEqualTo("OK");
            List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
            assertThat(rows).hasSize(6);
            assertThat(allCodes(body)).contains("CS-P1", "RD-P1", "SA-P1-INT", "SA-P1-SUP",
                    "SB-P2-SUP", "SA-P1-OTHER");
            String customer = bodyFor(session, "?doc=CS-P1");
            assertThat(customer).contains("\"before\":\"100.00\"").contains("\"after\":\"120.00\"")
                    .contains(SECRET_CUSTOMER_REASON);
            String recon = bodyFor(session, "?doc=RD-P1");
            assertThat(recon).contains(SECRET_SNAPSHOT_AMOUNT).contains("\"diff\":\"20.00\"");
            String exec = bodyFor(session, "?doc=SA-P1-SUP");
            assertThat(exec).contains(SECRET_INTERNAL_NOTE).contains(SECRET_SUPPLIER_REASON);
        }
    }

    @Test
    @DisplayName("PM (仅执行侧/项目范围 mine): 只见可见项目执行侧行, 客户结算/对账确认整类不发且金额无泄露")
    void pmSeesOnlyVisibleProjectExecutionRowsWithoutCustomerMoney() {
        String body = getAs(pmCookie(), URL);
        assertThat(code(body)).isEqualTo("OK");
        assertThat(allCodes(body)).containsExactlyInAnyOrder("SA-P1-INT", "SA-P1-SUP", "SA-P1-OTHER");
        assertThat(body).doesNotContain("CS-P1").doesNotContain("RD-P1").doesNotContain("SB-P2-SUP")
                .doesNotContain(SECRET_CUSTOMER_REASON).doesNotContain(SECRET_SNAPSHOT_AMOUNT);
        String exec = bodyFor(pmCookie(), "?doc=SA-P1-SUP");
        assertThat(exec).contains("\"after\":\"1200.00\"").contains(SECRET_INTERNAL_NOTE);
    }

    @Test
    @DisplayName("供应商 (self 白名单): 只见本供应商 SUPPLIER 可见执行侧行, 内部行/内部字段/说明/客户金额不发")
    void supplierSeesOnlyOwnSupplierVisibleExecutionRows() {
        String body = getAs(supplierCookie(9101), URL);
        assertThat(code(body)).isEqualTo("OK");
        assertThat(allCodes(body)).containsExactlyInAnyOrder("SA-P1-SUP", "SB-P2-SUP");
        assertThat(body).doesNotContain("SA-P1-INT").doesNotContain("SA-P1-OTHER")
                .doesNotContain("CS-P1").doesNotContain("RD-P1")
                .doesNotContain(SECRET_CUSTOMER_REASON).doesNotContain(SECRET_SNAPSHOT_AMOUNT)
                .doesNotContain(SECRET_INTERNAL_NOTE).doesNotContain("internal_remark")
                .doesNotContain(SECRET_SUPPLIER_REASON);
        String exec = bodyFor(supplierCookie(9101), "?doc=SA-P1-SUP");
        assertThat(exec).contains("\"after\":\"1200.00\"").contains("\"label\":\"备注\"");
        assertThat(exec).doesNotContain(SECRET_SUPPLIER_REASON).doesNotContain(SECRET_INTERNAL_NOTE);
        var row = JsonPath.parse(exec).read("$.data.rows[0]", Map.class);
        assertThat(String.valueOf(row.get("actorName"))).isNotEqualTo("财务王五");
    }

    @SuppressWarnings("unchecked")
    private static List<String> allCodes(String body) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        return rows.stream().map(r -> String.valueOf(r.get("docCode"))).toList();
    }

    private String bodyFor(String session, String query) {
        return getAs(session, URL + query);
    }
}
