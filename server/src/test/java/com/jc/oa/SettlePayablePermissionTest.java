package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;
import org.junit.jupiter.api.Tag;

/**
 * 供应商余额读口权限与脱敏验收 (ticket 06 / T19):
 * 供应商门户只下发本家余额行, 付款备注/操作人脱敏、状态走门户词面、客户侧字段与其他供应商数据不出现;
 * 项目应付行 PM 按项目范围裁行; 供应商读项目汇总整键不发; PM/员工读供应商余额整键不发; 财务可见内部全量与备注.
 */
@Tag("data-safety") class SettlePayablePermissionTest extends SettleChainSupport {

    private static final String PM_USER = "scope_pm";
    private static final String PM_NICK = "链测·" + PM_USER;
    private static final String OTHER_PM = "链测·other_scope_pm";

    @BeforeEach
    void seed() {
        insertSup(9101, "范围供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "范围供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
        insertProject(9101, "PRJ-SCOPE-A", "范围项目甲", PM_NICK, SMOKE_NAME);
        insertProject(9102, "PRJ-SCOPE-B", "范围项目乙", OTHER_PM, SMOKE_NAME);
        insertApply(9301, "SA-2612-S01", 9101, "范围供应商甲", 9101, "2026-12", 5, 1, "镇江嘉创", 3, "100");
        insertLine(9301, "语音转写", "条", "1", "100", "100", "0");
        insertBill(9501, "SB-2612-S01", 9101, "范围供应商甲", "2026-12", "100", "100", "0", 8, null, null);
        jdbc.update("update settle_bill set paid_amount = 40 where id = 9501");
        insertPayment(9501, "2026-12-05", "40", "内部付款备注", "付财务");
        insertBillApply(9501, 9301);
        insertBill(9502, "SB-2612-S02", 9101, "范围供应商甲", "2026-11", "20", "20", "0", 1, null, null);
        insertApply(9302, "SA-2612-S02", 9102, "范围供应商乙", 9102, "2026-12", 5, 1, "镇江嘉创", 3, "500");
        insertLine(9302, "语音转写", "条", "1", "500", "500", "0");
    }

    @Test
    void supplierSeesOnlyOwnScopedSanitizedBalanceAndNoProjectAggregate() {
        String sup = supplierSession("scope_sup_1", "甲供应商门户号", 9101);
        String body = getAs(sup, "/api/settleSupplierBalances?month=2026-12");
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        assertThat(rows).hasSize(1);
        Map<String, Object> row = rows.get(0);
        assertThat(row).containsEntry("sup", "S-9101").containsEntry("actualUnpaidBalance", "80.00")
                .containsEntry("billUnpaidBalance", "80.00").containsEntry("partialRemaining", "60.00")
                .containsEntry("formedUnpaid", "20.00");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> bills = (List<Map<String, Object>>) row.get("bills");
        Map<String, Object> paidBill = bills.stream().filter(b -> "SB-2612-S01".equals(b.get("id")))
                .findFirst().orElseThrow();
        assertThat(paidBill).containsEntry("state", "支付中");
        @SuppressWarnings("unchecked")
        List<Map<String, Object>> pays = (List<Map<String, Object>>) paidBill.get("payments");
        assertThat(pays).singleElement().satisfies(p -> assertThat(p)
                .containsEntry("note", "").containsEntry("who", "我方"));
        Map<String, Object> pendingBill = bills.stream().filter(b -> "SB-2612-S02".equals(b.get("id")))
                .findFirst().orElseThrow();
        assertThat(pendingBill).containsEntry("state", "材料已提交");
        // 严格脱敏: 不含其他供应商、内部备注/操作人、内部状态词与客户侧金额
        assertThat(body).doesNotContain("S-9102", "范围供应商乙", "内部付款备注", "付财务",
                "待财务确认", "客户", "customer", "receivable");
        // 供应商读项目汇总/应付行整键不发
        String proj = getAs(sup, "/api/settlePayableRows?month=2026-12");
        assertThat(code(proj)).isEqualTo("OK");
        assertThat((Object) JsonPath.parse(proj).read("$.data.rows")).isNull();
    }

    @Test
    void pmScopedToOwnProjectsAndBlockedFromSupplierBalances() {
        String pm = minePmSession(PM_USER, PM_NICK);
        String proj = getAs(pm, "/api/settlePayableRows?month=2026-12");
        assertThat(code(proj)).as(proj).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(proj).read("$.data.rows");
        assertThat(rows).extracting(r -> r.get("proj")).containsExactly("PRJ-SCOPE-A");
        String bal = getAs(pm, "/api/settleSupplierBalances?month=2026-12");
        assertThat(code(bal)).isEqualTo("OK");
        assertThat((Object) JsonPath.parse(bal).read("$.data.rows")).isNull();
    }

    @Test
    void employeeBlockedAndFinanceSeesInternalFullRows() {
        String emp = roleSession("scope_emp", "employee", "[]");
        String empBal = getAs(emp, "/api/settleSupplierBalances?month=2026-12");
        assertThat(code(empBal)).isEqualTo("OK");
        assertThat((Object) JsonPath.parse(empBal).read("$.data.rows")).isNull();

        String fin = roleSession("scope_fin", "finance", "[\"act:settle.balance.view\",\"act:project.tab.all\"]");
        String finBal = getAs(fin, "/api/settleSupplierBalances?month=2026-12");
        assertThat(code(finBal)).isEqualTo("OK");
        List<Map<String, Object>> all = JsonPath.parse(finBal).read("$.data.rows");
        assertThat(all).extracting(r -> r.get("sup")).containsExactly("S-9101", "S-9102");
        assertThat(finBal).contains("内部付款备注", "付财务", "待财务确认");
        List<Map<String, Object>> finProj = JsonPath.parse(
                getAs(fin, "/api/settlePayableRows?month=2026-12")).read("$.data.rows");
        assertThat(finProj).extracting(r -> r.get("proj"))
                .containsExactly("PRJ-SCOPE-A", "PRJ-SCOPE-B");
    }

    private String getAs(String session, String path) {
        var resp = rest.exchange(path, org.springframework.http.HttpMethod.GET,
                new org.springframework.http.HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String minePmSession(String username, String nickname) {
        Long uid = ensureUser(username, nickname, SMOKE_PASSWORD);
        String roleKey = "scope_" + username + "_r";
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 994, 5, 0, false)", roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "'{\"base\":\"pm\",\"points\":[\"act:project.tab.pm\"]}'::jsonb from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, SMOKE_PASSWORD);
    }
}
