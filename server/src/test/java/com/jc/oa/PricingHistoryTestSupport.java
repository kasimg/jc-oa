package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 历史计价台账集成测试夹具 (operating-accounts ticket 06):
 * 角色会话/供应商门户桩/台账读口/客户结算保存/导出与缺失造数帮手.
 */
@SuppressWarnings("unchecked")
abstract class PricingHistoryTestSupport extends InquiryTestSupport {

    protected static final String PH_BIZ_NICK = BIZ_NICK;
    protected static final String PH_PM_NICK = "历史计价PM";
    protected static final String PH_EMPLOYEE_NICK = "历史计价员工";
    protected static final String PH_HR_NICK = "历史计价人事";
    protected static final String PH_SUPPLIER_NICK = "历史计价供应商";

    @BeforeEach
    void cleanPricingHistory() {
        OaTime.pinForTest(LocalDateTime.of(2026, 11, 15, 10, 0));
        cleanTables("pricing_history");
        resetSequence("pricing_history");
        seedPricingDicts();
    }

    @AfterEach
    void resetPricingHistoryClock() {
        OaTime.pinForTest(null);
    }

    private void seedPricingDicts() {
        for (String[] row : new String[][] {
                {"dataType", "内容审核"}, {"dataType", "语音转写"}, {"dataType", "文本情感"},
                {"unit", "分钟"}, {"unit", "条"}, {"unit", "帧"}, {"unit", "张"}}) {
            jdbc.update("insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status) "
                    + "select ?, ?, ?, 9, 0 where not exists (select 1 from sys_dict_data "
                    + "where dict_type = ? and dict_value = ?)", row[0], row[1], row[1], row[0], row[1]);
        }
    }

    protected long insertPricingCustomer(String code, String name, String industry) {
        long id = insertCustomer(code, name);
        jdbc.update("update cus_customer set industry = ?, biz_owner = ?, biz_owners = ? where id = ?",
                industry, PH_BIZ_NICK, PH_BIZ_NICK, id);
        return id;
    }

    protected String createStage(String name, List<String> stages) {
        String json = post("/api/pricingConfig/customerStageSave",
                Map.of("name", name, "stages", stages, "sortNo", 1));
        assertThat(code(json)).as(json).isEqualTo("OK");
        return jdbc.queryForObject("select id::text from prj_customer_stage where name = ? and deleted = false",
                String.class, name);
    }

    protected String scopedRoleSession(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 996, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "?::jsonb from sys_role where role_key = ?",
                String.format("{\"base\":\"%s\",\"points\":%s}", base, pointsJson), roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, PW);
    }

    protected String pmMineCookie() {
        return scopedRoleSession("ph_pm", PH_PM_NICK, "ph_pm_rl", "pm", 5,
                "[\"menu:pricingHistory\",\"page:pricingHistory\",\"act:project.tab.pm\"]");
    }

    protected String employeePricingCookie() {
        return scopedRoleSession("ph_emp", PH_EMPLOYEE_NICK, "ph_emp_rl", "employee", 5, "[]");
    }

    protected String hrPricingCookie() {
        return scopedRoleSession("ph_hr", PH_HR_NICK, "ph_hr_rl", "hr", 1, "[]");
    }

    protected String supplierPricingCookie() {
        return scopedRoleSession("ph_sup", PH_SUPPLIER_NICK, "ph_sup_rl", "supplier", 5, "[]");
    }

    protected long insertPortalSupplier(String name) {
        // 门户账号判据 s[0-9]{4}: 供应商 id 必须留在 4 位段内, 不受他域高位桩 (如 97807) 污染
        long id = jdbc.queryForObject("select coalesce(max(id), 9000) + 1 from sup_supplier "
                + "where id between 9000 and 9998", Long.class);
        long contactId = jdbc.queryForObject("select coalesce(max(id), 9000) + 1 from sup_contact", Long.class);
        long bankId = jdbc.queryForObject("select coalesce(max(id), 9000) + 1 from sup_bank_account", Long.class);
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry, status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01', 10, 6, true, true,
                    '身份证', '110000000000000000', DATE '2030-01-01', 0, now())
                """, id, name);
        insertFrameworkAgreement(id, "HT-PH-" + id);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 1, true, now())
                """, contactId, id, "历史计价联系人", "138" + String.format("%08d", id % 100000000L));
        jdbc.update("""
                insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '工商银行桩分行', '0000', ?, ?, true, now())
                """, bankId, id, "4402****" + id, name);
        SettlePortalFixture.grantPortal(jdbc, passwordEncoder, id, name);
        return id;
    }

    protected List<Map<String, Object>> historyRows(String session, String query) {
        String body = getAs(session, "/api/pricingHistory" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> historyData(String session, String query) {
        String body = getAs(session, "/api/pricingHistory" + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data");
    }

    protected static List<Map<String, Object>> rowsWhere(List<Map<String, Object>> rows,
            String field, Object value) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            if (String.valueOf(value).equals(String.valueOf(row.get(field)))) {
                out.add(row);
            }
        }
        return out;
    }

    protected ResponseEntity<byte[]> exportHistory(String session, Map<String, Object> body) {
        return rest.exchange("/api/pricingHistory/export", HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), byte[].class);
    }

    protected String saveCustomerPeriod(String session, Map<String, Object> body) {
        if (body.get("recordId") != null && !body.containsKey("version")) {
            List<Integer> versions = jdbc.queryForList(
                    "select version from settle_customer where id = ?", Integer.class,
                    Long.valueOf(String.valueOf(body.get("recordId"))));
            if (!versions.isEmpty()) {
                body.put("version", versions.get(0));
            }
        }
        return postAs(session, "/api/settle/customer-save", body);
    }

    protected Map<String, Object> customerLine(String customerPricingId, Object qty, Object ar) {
        Map<String, Object> line = new LinkedHashMap<>();
        line.put("customerPricingId", customerPricingId);
        line.put("qty", qty);
        if (ar != null) {
            line.put("ar", ar);
        }
        return line;
    }
}
