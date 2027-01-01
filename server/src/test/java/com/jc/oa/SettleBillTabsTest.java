package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 工单 06: 结算申请与结算单页签权限化及写闸同源收口集成测试。
 */
@Tag("data-safety")
public class SettleBillTabsTest extends SettleTestSupport {

    private static final String PW = "SettleTabs123";
    private static final String BIZ_A = "结算分签商务甲";
    private static final String BIZ_B = "结算分签商务乙";
    private static final String PM_A = "结算分签PM甲";

    private String bizOnlyCookie;
    private String allAndBizCookie;
    private String noBillPointCookie;
    private String pmTabOnlyCookie;
    private String supplierCookie;

    @BeforeEach
    void seedFixture() {
        jdbc.update("delete from settle_bill_apply where bill_id in (9701, 9702, 9703)");
        jdbc.update("delete from settle_bill where id in (9701, 9702, 9703)");
        jdbc.update("delete from settle_apply where id in (9601, 9602, 9603)");
        jdbc.update("delete from prj_project where id in (9501, 9502)");
        jdbc.update("delete from sup_bank_account where supplier_id in (9501, 9502)");
        jdbc.update("delete from sup_contact where supplier_id in (9501, 9502)");
        jdbc.update("delete from sup_framework_agreement where supplier_id in (9501, 9502)");
        jdbc.update("delete from sup_supplier where id in (9501, 9502)");
        insertSup(9501, "分签供应商甲", "联系人", "4402****9501");
        insertSup(9502, "分签供应商乙", "联系人", "4402****9502");
        insertProject(9501, "PRJ-BT-A", "商务甲项目", PM_A, BIZ_A);
        insertProject(9502, "PRJ-BT-B", "商务乙项目", "其他PM", BIZ_B);
        jdbc.update("update prj_project set biz_owners = ?::jsonb, biz_owner = ? where id = 9501",
                "[\"" + BIZ_A + "\"]", BIZ_A);
        jdbc.update("update prj_project set biz_owners = ?::jsonb, biz_owner = ? where id = 9502",
                "[\"" + BIZ_B + "\"]", BIZ_B);

        insertApply(9601, "SA-BT-01", 9501, "分签供应商甲", 9501, "2026-10", 5, 1, "镇江嘉创", 3, "100");
        insertApply(9602, "SA-BT-02", 9502, "分签供应商乙", 9502, "2026-10", 5, 1, "镇江嘉创", 3, "200");
        insertApply(9603, "SA-BT-03", 9501, "分签供应商甲", 9502, "2026-10", 2, 1, "镇江嘉创", 3, "300");

        insertBill(9701, "SB-BT-01", 9501, "分签供应商甲", "2026-10", "100", "100", "0", 2, null, "E2-4");
        insertBillApply(9701, 9601);
        insertBill(9702, "SB-BT-02", 9502, "分签供应商乙", "2026-10", "200", "200", "0", 2, null, "E2-4");
        insertBillApply(9702, 9602);
        insertBill(9703, "SB-BT-03", 9501, "分签供应商甲", "2026-11", "50", "50", "0", 2, null, "E2-4");

        bizOnlyCookie = login(bindRole("sbt_biz_only", BIZ_A, "sbt_biz_only_r", "business", 1,
                "[\"act:settle.tab.bill\",\"act:settle.bill.biz\",\"act:project.tab.biz\"]"));
        allAndBizCookie = login(bindRole("sbt_all_biz", BIZ_A, "sbt_all_biz_r", "business", 1,
                "[\"act:settle.tab.bill\",\"act:settle.bill.biz\",\"act:settle.bill.all\",\"act:settle.record.all\",\"act:project.tab.biz\"]"));
        noBillPointCookie = login(bindRole("sbt_none", PM_A, "sbt_none_r", "pm", 5,
                "[\"act:settle.tab.record\"]"));
        pmTabOnlyCookie = login(bindRole("sbt_pm_tab", PM_A, "sbt_pm_tab_r", "pm", 5,
                "[\"act:settle.tab.record\",\"act:project.tab.pm\"]"));
        supplierCookie = loginSession("s9501", SettleTestSupport.SMOKE_PASSWORD);
    }

    @Test
    @DisplayName("settleBillTabs: 仅支持 biz/all 两签，mine 与非法签 STL-0038，无点 STL-0037")
    void billTabsContractAndPermissionPoints() {
        assertThat(code(get("/api/settleBillTabs?tab=mine", allAndBizCookie))).isEqualTo("STL-0038");
        assertThat(code(get("/api/settleBillTabs?tab=unknown", allAndBizCookie))).isEqualTo("STL-0038");
        assertThat(code(get("/api/settleBillTabs", allAndBizCookie))).isEqualTo("STL-0038");

        assertThat(code(get("/api/settleBillTabs?tab=all", bizOnlyCookie))).isEqualTo("STL-0037");
        assertThat(code(get("/api/settleBillTabs?tab=biz", noBillPointCookie))).isEqualTo("STL-0037");
        assertThat(code(get("/api/settleBillTabs?tab=all", noBillPointCookie))).isEqualTo("STL-0037");

        assertThat(ids(get("/api/settleBillTabs?tab=biz", bizOnlyCookie), "SB-BT-"))
                .containsExactly("SB-BT-01");
        assertThat(ids(get("/api/settleBillTabs?tab=all", allAndBizCookie), "SB-BT-"))
                .containsExactlyInAnyOrder("SB-BT-01", "SB-BT-02", "SB-BT-03");
        assertThat(ids(get("/api/settleBillTabs?tab=biz", allAndBizCookie), "SB-BT-"))
                .containsExactly("SB-BT-01");
    }

    @Test
    @DisplayName("settleBills 老读口 serverFiltered: all 全量 / 仅 biz 本人商务 / 无点空集 / 撤 all 立即收窄")
    void settleBillsServerFilteredAndRevokeAll() {
        assertThat(ids(get("/api/settleBills", allAndBizCookie), "SB-BT-"))
                .containsExactlyInAnyOrder("SB-BT-01", "SB-BT-02", "SB-BT-03");
        assertThat(ids(get("/api/settleBills", bizOnlyCookie), "SB-BT-"))
                .containsExactly("SB-BT-01");
        assertThat(ids(get("/api/settleBills", noBillPointCookie), "SB-BT-")).isEmpty();

        // 撤掉 act:settle.bill.all 后: tab=all 被拒，老读口收窄为 biz
        jdbc.update("update sys_field_data set data = "
                + "'{\"base\":\"business\",\"points\":[\"act:settle.tab.bill\",\"act:settle.bill.biz\","
                + "\"act:project.tab.biz\"]}'::jsonb "
                + "where biz_object = 'sysadmin.role' and biz_id in (select id from sys_role where role_key = 'sbt_all_biz_r')");
        assertThat(code(get("/api/settleBillTabs?tab=all", allAndBizCookie))).isEqualTo("STL-0037");
        assertThat(ids(get("/api/settleBills", allAndBizCookie), "SB-BT-"))
                .containsExactly("SB-BT-01");
    }

    @Test
    @DisplayName("settleApplies 老读口 serverFiltered: record.all 全量, 无全量点按 mine∪pending∪biz (与 mySettleApplies 四签同源)")
    void settleAppliesServerFilteredAndRevokeAll() {
        assertThat(ids(get("/api/settleApplies", allAndBizCookie), "SA-BT-"))
                .containsExactlyInAnyOrder("SA-BT-01", "SA-BT-02", "SA-BT-03");
        // bizOnlyCookie 虽无 record.all, 但商务负责人是 BIZ_A -> 可见 PRJ-BT-A 的 SA-BT-01
        assertThat(ids(get("/api/settleApplies", bizOnlyCookie), "SA-BT-"))
                .containsExactly("SA-BT-01");
        // pmTabOnlyCookie 持 act:project.tab.pm -> 按项目页签可见项目 PRJ-BT-A 裁行, 见 SA-BT-01 (ADR 0028)
        assertThat(ids(get("/api/settleApplies", pmTabOnlyCookie), "SA-BT-")).containsExactly("SA-BT-01");
        // noBillPointCookie 无 record.all 且无本人发起/待审/商务 -> 空
        assertThat(ids(get("/api/settleApplies", noBillPointCookie), "SA-BT-")).isEmpty();

        // 撤掉 act:settle.record.all 后: mySettleApplies?tab=all 被拒，老读口收窄为 biz 项目 SA-BT-01
        jdbc.update("update sys_field_data set data = "
                + "'{\"base\":\"business\",\"points\":[\"act:settle.tab.bill\",\"act:settle.bill.biz\","
                + "\"act:settle.bill.all\",\"act:project.tab.biz\"]}'::jsonb "
                + "where biz_object = 'sysadmin.role' and biz_id in (select id from sys_role where role_key = 'sbt_all_biz_r')");
        assertThat(code(get("/api/mySettleApplies?tab=all", allAndBizCookie))).isEqualTo("STL-0037");
        assertThat(ids(get("/api/settleApplies", allAndBizCookie), "SA-BT-"))
                .containsExactly("SA-BT-01");
    }

    @Test
    @DisplayName("供应商隔离: settleBillTabs 拒绝/整键不发，settleBills 仍仅返回本供应商")
    void supplierWhitelistUnchanged() {
        String tabBiz = get("/api/settleBillTabs?tab=biz", supplierCookie);
        assertThat("STL-0037".equals(code(tabBiz)) || JsonPath.<Object>read(tabBiz, "$.data.rows") == null).isTrue();
        assertThat(ids(get("/api/settleBills", supplierCookie), "SB-BT-"))
                .containsExactlyInAnyOrder("SB-BT-01", "SB-BT-03");
    }

    private List<String> ids(String body, String prefix) {
        List<Map<String, Object>> rows = JsonPath.read(body, "$.data.rows");
        if (rows == null) {
            return List.of();
        }
        return rows.stream().map(r -> String.valueOf(r.get("id")))
                .filter(id -> id.startsWith(prefix)).toList();
    }

    private String bindRole(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        bindExistingRole(uid, roleKey, base, dataScope, pointsJson);
        return username;
    }

    private void bindExistingRole(Long uid, String roleKey, String base, int dataScope, String pointsJson) {
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 995, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                "{\"base\":\"" + base + "\",\"points\":" + pointsJson + "}", roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
    }

    private String login(String username) {
        return loginSession(username, PW);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
