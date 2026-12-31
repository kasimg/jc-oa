package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 数据范围回归与全角色审计测试共用夹具底座 ({@link DataScopeRegressionBaselineTest} /
 * {@link FullRoleDataScopeAuditTest})。
 */
public abstract class DataScopeTestSupport extends SysadminTestSupport {

    protected final Map<String, String> cookies = new LinkedHashMap<>();
    protected final Map<String, Long> userIds = new LinkedHashMap<>();
    protected final Map<String, String> nicks = new LinkedHashMap<>();

    protected void createRoleUsers(List<String> roles, String userPrefix, String nickPrefix) {
        for (String role : roles) {
            String uname = userPrefix + role;
            String nick = nickPrefix + role;
            Long uid = ensureUser(uname, nick, PW);
            Long roleId = jdbc.queryForObject(
                    "select id from sys_role where role_key = ? and deleted = false", Long.class, role);
            jdbc.update("delete from sys_user_role where user_id = ?", uid);
            jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", uid, roleId);
            if ("supplier".equals(role)) {
                jdbc.update("update sys_user set user_type = 1 where id = ?", uid);
            }
            userIds.put(role, uid);
            nicks.put(role, nick);
            cookies.put(role, loginSession(uname, PW));
        }
    }

    protected void insertSup(long id, String name, String addr, String phonePrefix, Long bindUserId) {
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, person_id_type, person_id_no, person_id_expiry,
                    status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '标注团队', ?, 0, DATE '2020-01-01',
                    10, 6, true, true, '身份证', '110000000000000000', DATE '2030-01-01', 0, now())
                """, id, name, addr);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, user_id, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 1, true, ?, now())
                """, id, id, name + "联系人", phonePrefix + id, bindUserId);
    }

    protected void insertCustomer(long id, String code, String name, String shortName, String bizOwner, String bizJson) {
        jdbc.update("""
                insert into cus_customer (id, code, name, short_name, industry, biz_owner, biz_owners, status, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 'AI', ?, ?::jsonb, 1, now())
                """, id, code, name, shortName, bizOwner, bizJson);
    }

    protected void insertProjectWithPricing(long id, String code, String name, long customerId,
            String pm, String pms, String bizOwners, String bizOwner,
            String members, String assistants, long supplierId) {
        jdbc.update("""
                insert into prj_project (id, code, name, status, customer_id, pm, pms, biz_owners, biz_owner,
                    members, assistants, start_on, created_at, updated_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, 1, ?, ?, ?::jsonb, ?::jsonb, ?, ?::jsonb, ?::jsonb, current_date, now(), now())
                """, id, code, name, customerId, pm, pms, bizOwners, bizOwner, members, assistants);
        jdbc.update("""
                insert into prj_pricing (project_id, supplier_id, data_type, unit, stage)
                values (?, ?, '标注', '条', '标注')
                """, id, supplierId);
    }

    protected String getAs(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).as("HTTP status for %s", path).isEqualTo(200);
        return resp.getBody();
    }

    protected String postAs(String path, String session, Map<String, Object> body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected static Object rowsRaw(String body) {
        Object data = JsonPath.parse(body).read("$.data");
        return data == null ? null : JsonPath.parse(body).read("$.data['rows']", Object.class);
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> fixtureRowsByField(String body, String field, String prefix) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream().filter(r -> String.valueOf(r.get(field)).startsWith(prefix)).toList();
    }

    protected static List<String> fixtureValues(String body, String field, String prefix) {
        return fixtureRowsByField(body, field, prefix).stream()
                .map(r -> String.valueOf(r.get(field))).toList();
    }

    protected static boolean deniedOrNullRows(String body, String expectedErrorCode) {
        Object data = JsonPath.parse(body).read("$.data");
        if (data == null) {
            return expectedErrorCode.equals(JsonPath.parse(body).read("$.code", String.class));
        }
        return JsonPath.parse(body).read("$.data.rows") == null;
    }
}
