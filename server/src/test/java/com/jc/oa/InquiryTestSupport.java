package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 询报价记录集成测试夹具: 复用项目域夹具 (真 HTTP/Session/项目桩), 补角色账号与询报价报文帮手。
 */
public abstract class InquiryTestSupport extends ProjectTestSupport {

    protected static final String PW = "InquiryTest123";
    protected static final String BIZ_USER = "inq_biz";
    protected static final String BIZ_NICK = "询价测试商务";
    protected static final String FIN_USER = "inq_fin";
    protected static final String FIN_NICK = "询价测试财务";
    protected static final String PM_USER = "inq_pm";
    protected static final String PM_NICK = "询价测试项目经理";
    protected static final String EMP_USER = "inq_emp";
    protected static final String EMP_NICK = "询价测试员工";
    protected static final String HR_USER = "inq_hr";
    protected static final String HR_NICK = "询价测试人事";

    protected long insertCustomer(String code, String name) {
        return jdbc.queryForObject("""
                insert into cus_customer (code, name, short_name, status, biz_owners, biz_owner)
                values (?, ?, ?, 0, '管理员', '管理员') returning id
                """, Long.class, code, name, name);
    }

    protected String businessCookie() {
        ensureRoleUser(BIZ_USER, BIZ_NICK, "inq_biz_rl", "business",
                "[\"menu:inquiry\",\"page:inquiry\",\"act:inquiry.view\",\"act:inquiry.edit\","
                        + "\"act:pricingHistory.all\",\"act:project.tab.all\"]");
        return loginSession(BIZ_USER, PW);
    }

    protected String financeCookie() {
        ensureRoleUser(FIN_USER, FIN_NICK, "inq_fin_rl", "finance",
                "[\"menu:inquiry\",\"page:inquiry\",\"act:inquiry.view\","
                        + "\"act:pricingHistory.all\",\"act:project.tab.all\"]");
        return loginSession(FIN_USER, PW);
    }

    protected String pmCookie() {
        ensureRoleUser(PM_USER, PM_NICK, "inq_pm_rl", "pm", "[]");
        return loginSession(PM_USER, PW);
    }

    protected String employeeCookie() {
        ensureRoleUser(EMP_USER, EMP_NICK, "inq_emp_rl", "employee", "[]");
        return loginSession(EMP_USER, PW);
    }

    protected String hrCookie() {
        ensureRoleUser(HR_USER, HR_NICK, "inq_hr_rl", "hr", "[]");
        return loginSession(HR_USER, PW);
    }

    private void ensureRoleUser(String username, String nickname, String roleKey, String base,
            String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 996, 1, 0, false)", roleKey, roleKey);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "?::jsonb from sys_role r where r.role_key = ?",
                String.format("{\"base\":\"%s\",\"points\":%s}", base, pointsJson), roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
    }

    /** 标准询报价表单体 (客户 id 可空时给潜在客户名称); 可通过 over 覆盖任何键 */
    protected static Map<String, Object> inquiryBody(Long customerId, String customerName,
            Map<String, Object> over) {
        Map<String, Object> body = new LinkedHashMap<>();
        if (customerId != null) {
            body.put("customerId", String.valueOf(customerId));
        }
        if (customerName != null) {
            body.put("customerName", customerName);
        }
        body.put("bizDate", "2026-12-01");
        body.put("stage", "标注");
        body.put("dataType", "语音转写");
        body.put("unit", "小时");
        body.put("queue", "Q-01");
        body.put("quotePrice", "12.5");
        body.put("quoteAmount", "1250.00");
        body.put("conditions", List.of(
                Map.of("name", "人员资质", "value", "3年以上经验"),
                Map.of("name", "采集环境", "value", "安静室内")));
        body.put("rawNote", "客户原话：需支持方言");
        body.put("attachments", List.of(Map.of("id", "f1", "name", "报价单.pdf",
                "size", 1024, "type", "application/pdf",
                "path", "inquiry/202612/abcdef123456_报价单.pdf")));
        body.put("source", "客户询价单");
        if (over != null) {
            body.putAll(over);
        }
        return body;
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected ResponseEntity<String> postRawStatus(String session, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
    }

    protected String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> listOfRows(String body) {
        return read(body, "$.data.rows", List.class);
    }

    protected static Map<String, Object> dataOf(String body) {
        return read(body, "$.data", Map.class);
    }

    protected int countRows(String table) {
        Integer count = jdbc.queryForObject("select count(*) from " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
