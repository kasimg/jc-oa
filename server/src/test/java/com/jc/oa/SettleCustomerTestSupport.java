package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 客户结算集成测试夹具: 客户环节字典/客户侧计价组合/角色账号/带会话请求。
 */
public abstract class SettleCustomerTestSupport extends SettleTestSupport {

    protected static final String PW = "SettleCust123";
    protected static final String BIZ_USER = "settle_cust_biz";
    protected static final String BIZ_NICK = "客户结算商务";
    protected static final String PM_USER = "settle_cust_pm";
    protected static final String PM_NICK = "客户结算PM";
    protected static final String SUP_USER = "settle_cust_sup";
    protected static final String SUP_NICK = "客户结算供应商用户";
    protected static final String EMP_USER = "settle_cust_emp";
    protected static final String EMP_NICK = "客户结算员工";
    private static final String BIZ_ROLE = "settle_cust_biz_rl";
    private static final String PM_ROLE = "settle_cust_pm_rl";
    private static final String EMP_ROLE = "settle_cust_emp_rl";

    /** 项目桩: 商务负责人 = BIZ_NICK, 客户环节 9201/9202, 清掉 insertProject 自带的默认计价行 */
    protected long fixtureProject(long id, String code, String name) {
        insertProject(id, code, name, PM_NICK, BIZ_NICK);
        jdbc.update("delete from prj_pricing where project_id = ?", id);
        seedStages();
        setProjectCustomerStages(id, "[\"9201\",\"9202\"]");
        return id;
    }

    /** 客户环节字典两行 (标注+质检 / 采集) */
    protected void seedStages() {
        jdbc.update("""
                insert into prj_customer_stage (id, name, stages, sort_no)
                OVERRIDING SYSTEM VALUE values (9201, '标注+质检', '["标注","质检"]'::jsonb, 0),
                    (9202, '采集', '["采集"]'::jsonb, 1)
                on conflict (id) do nothing
                """);
    }

    /** 直插客户侧计价组合行 (带 AR/队列/备注) */
    protected long insertCustomerCombo(long projectId, String type, String unit, String stage,
            String ar, String queue, String remark) {
        return jdbc.queryForObject("""
                insert into prj_pricing (project_id, data_type, unit, stage, ar_price, queue, remark)
                values (?, ?, ?, ?, ?::numeric, ?, ?) returning id
                """, Long.class, projectId, type, unit, stage, ar, queue, remark);
    }

    protected void setProjectCustomerStages(long projectId, String idsJson) {
        jdbc.update("update prj_project set customer_stage_ids = ?::jsonb where id = ?",
                idsJson, projectId);
    }

    /** 直插明细行并落 stage 载体 (coef 空走库默认 100); 返回明细行 id */
    protected long insertLineWithStage(long applyId, String type, String unit, String stage,
            String qty, String price, String amount, String bonus, Integer coef) {
        Long lineId = jdbc.queryForObject("""
                insert into settle_apply_line (apply_id, data_type, unit, qty, price, amount, bonus, coef)
                values (?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?)
                returning id
                """, Long.class, applyId, type, unit, qty, price, amount, bonus,
                coef == null ? 100 : coef);
        if (stage != null && !stage.isEmpty()) {
            jdbc.update("""
                    insert into sys_field_data (biz_object, biz_id, data)
                    values ('settle_apply_line', ?, ?::jsonb)
                    """, lineId, String.format("{\"stage\":\"%s\"}", stage));
        }
        return lineId;
    }

    /** 直插供应商侧明细带队列/计价备注快照 (V307) 并落 stage 载体 */
    protected long insertApplyLineMeta(long applyId, String type, String unit, String stage,
            String qty, String price, String amount, String bonus, Integer coef, String queue,
            String pricingRemark) {
        Long lineId = jdbc.queryForObject("""
                insert into settle_apply_line (apply_id, data_type, unit, qty, price, amount, bonus, coef,
                    queue, pricing_remark)
                values (?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?::numeric, ?, ?, ?)
                returning id
                """, Long.class, applyId, type, unit, qty, price, amount, bonus,
                coef == null ? 100 : coef, queue, pricingRemark);
        if (stage != null && !stage.isEmpty()) {
            jdbc.update("""
                    insert into sys_field_data (biz_object, biz_id, data)
                    values ('settle_apply_line', ?, ?::jsonb)
                    """, lineId, String.format("{\"stage\":\"%s\"}", stage));
        }
        return lineId;
    }

    /** 申请批次号桩 (V236: batch_code 空 = 单张, 读侧回退自身单号) */
    protected void setBatch(long applyId, String batch) {
        jdbc.update("update settle_apply set batch_code = ? where id = ?", batch, applyId);
    }

    /** pricingKey 单源口径 (与服务端 SettleCustomerMapping 同式): trim 后 5 元组 JSON 数组串 */
    protected static String pricingKey(String csId, String type, String unit, String queue,
            String remark) {
        return "[\"" + trimKey(csId) + "\",\"" + trimKey(type) + "\",\"" + trimKey(unit)
                + "\",\"" + trimKey(queue) + "\",\"" + trimKey(remark) + "\"]";
    }

    private static String trimKey(String value) {
        return value == null ? "" : value.trim();
    }

    /** 第二家供应商桩 (insertSup 手机号恒同, 两家会撞 uk_sup_contact_phone; 列形状照 insertSup) */
    protected long insertSecondSup(long id, String name, String contact, String acct) {
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry, status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, '身份证',
                    ?, DATE '2030-01-01', 0, now())
                """, id, name, String.format("11000000000000%05d", id));
        insertFrameworkAgreement(id, "HT-" + id);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 1, true, now())
                """, id, id, contact, "13800000" + id);
        jdbc.update("""
                insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '工商银行桩分行', '0000', ?, ?, true, now())
                """, id, id, acct, name);
        return id;
    }

    /** 商务负责人账号 (base=business, 持 act:project.tab.biz 页签点) 会话 */
    protected String bizCookie() {
        ensureRoleUser(BIZ_USER, BIZ_NICK, BIZ_ROLE, "business", "[\"act:project.tab.biz\"]");
        return loginSession(BIZ_USER, PW);
    }

    /** 普通员工账号 (base=employee, 非商务负责人) 会话 */
    protected String employeeCookie() {
        ensureRoleUser(EMP_USER, EMP_NICK, EMP_ROLE, "employee", "[]");
        return loginSession(EMP_USER, PW);
    }

    /** PM 账号 (base=pm, 非商务负责人) 会话 */
    protected String pmCookie() {
        ensureRoleUser(PM_USER, PM_NICK, PM_ROLE, "pm", "[]");
        return loginSession(PM_USER, PW);
    }

    /** 供应商会话 (无角色 + 主联系人挂载 → sid 解析得供应商身份) */
    protected String supplierCookie(long supId) {
        Long uid = ensureUser(SUP_USER, SUP_NICK, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sup_contact where user_id = ?", uid);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = ? and is_main = true",
                uid, supId);
        return loginSession(SUP_USER, PW);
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

    protected String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    protected static Map<String, Object> rowsOf(String body) {
        return JsonPath.parse(body).read("$.data.rows", Map.class);
    }

    protected static Map<String, Object> dataOf(String body) {
        return JsonPath.parse(body).read("$.data");
    }

    @SuppressWarnings("unchecked")
    protected static List<Map<String, Object>> linesOf(Map<String, Object> view) {
        return (List<Map<String, Object>>) view.get("lines");
    }
}
