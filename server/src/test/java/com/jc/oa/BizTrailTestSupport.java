package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.trail.dto.TrailDocumentInput;
import com.jc.oa.common.trail.service.BizTrailWriteService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;
import org.springframework.transaction.PlatformTransactionManager;

import java.net.URI;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 统一业务留痕与时间线集成测试夹具 (ticket 02): 9100 段项目/供应商/角色桩 + 留痕表清理。
 * 写侧走扩展钩子 {@link BizTrailWriteService} (与业务同一事务), 读侧走真实 HTTP 会话。
 */
public abstract class BizTrailTestSupport extends OaIntegrationTest {

    protected static final String PW = "TrailTest123";
    protected static final String ADMIN_USER = "trail_admin";
    protected static final String ADMIN_NICK = "留痕管理员";
    protected static final String BIZ_USER = "trail_biz";
    protected static final String BIZ_NICK = "留痕商务";
    protected static final String FIN_USER = "trail_fin";
    protected static final String FIN_NICK = "留痕财务";
    protected static final String PM_USER = "trail_pm";
    protected static final String PM_NICK = "留痕PM";
    protected static final String EMP_USER = "trail_emp";
    protected static final String EMP_NICK = "留痕员工";
    protected static final String SUP_USER = "trail_sup";
    protected static final String SUP_NICK = "留痕供应商";
    protected static final String SUP_CODE = "S-9101";
    protected static final String CUSTOMER_ID_FIXTURE = "91880001";
    protected static final String EXTRA_PM_NICK = "别家PM";

    @Autowired
    protected PlatformTransactionManager txManager;
    @Autowired
    protected BizTrailWriteService trailWrite;

    @BeforeEach
    void cleanBizTrailFixtures() {
        jdbc.update("delete from biz_trail_record");
        jdbc.update("delete from prj_pricing where project_id between 9100 and 9199");
        jdbc.update("delete from prj_project where id between 9100 and 9199");
        jdbc.update("delete from prj_customer_stage where id between 9200 and 9299");
        jdbc.update("delete from sup_bank_account where id between 9100 and 9199 or supplier_id between 9100 and 9199");
        jdbc.update("delete from sup_contact where id between 9100 and 9199 or supplier_id between 9100 and 9199");
        jdbc.update("delete from sup_supplier where id between 9100 and 9199");
        jdbc.update("delete from cus_customer where id = 91880001");
        jdbc.update("delete from sys_user_role where user_id in (select id from sys_user where username like 'trail_%')");
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key like 'trail_%')");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key like 'trail_%')");
        jdbc.update("delete from sys_role where role_key like 'trail_%'");
        jdbc.update("delete from sys_user where username like 'trail_%'");
        resetSequence("biz_trail_record");
        resetSequence("prj_project");
        resetSequence("prj_customer_stage");
        resetSequence("sup_supplier");
        resetSequence("sup_contact");
        resetSequence("sup_bank_account");
    }

    @AfterEach
    void resetPinnedClock() {
        OaTime.pinForTest(null);
    }

    /** 项目桩 (pm/成员 = pmName; 商务负责人 = BIZ_NICK); 入 9100 段。 */
    protected long insertProject(long id, String code, String name, String pmName) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880001, '留痕客户', 'TRL-C9188', 0, ?, ?)
                on conflict (id) do nothing
                """, BIZ_NICK, BIZ_NICK);
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms,
                    members, biz_owners, biz_owner, created_by, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 1, 91880001, ?,
                    jsonb_build_array(?), jsonb_build_array(?), jsonb_build_array(?), ?, 1, now())
                """, id, code, name, pmName, pmName, pmName, BIZ_NICK, BIZ_NICK);
        return id;
    }

    /** 供应商桩 (主联系人 + 默认账户; 供 supplier self 白名单会话 sid 解析)。 */
    protected long insertSupplier(long id, String name) {
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement,
                    person_id_type, person_id_no, person_id_expiry, status, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, 1, false, '标注团队', '桩地址', 0,
                    DATE '2020-01-01', 10, 6, true, true, '身份证',
                    ?, DATE '2030-01-01', 0, now())
                """, id, name, String.format("11000000000000%05d", id));
        insertFrameworkAgreement(id, "HT-" + id);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 1, true, now())
                """, id, id, "供应商联系人", "13800000" + id);
        jdbc.update("""
                insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '工商银行桩分行', '0000', ?, ?, true, now())
                """, id, id, "62220000" + id, name);
        return id;
    }

    /** 建或复用测试账号并绑定独立角色 (dataScope 决定 RoleView.scope: 1=all, 5=mine)。 */
    protected String roleCookie(String username, String nickname, String roleKey, String base,
            int dataScope) {
        return roleCookie(username, nickname, roleKey, base, "[]", dataScope);
    }

    protected String roleCookie(String username, String nickname, String roleKey, String base,
            String pointsJson, int dataScope) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("""
                insert into sys_role (name, role_key, order_num, data_scope, status, is_preset)
                values (?, ?, 980, ?, 0, false)
                """, nickname, roleKey, dataScope);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id, ?::jsonb from sys_role r where r.role_key = ?
                """, String.format("{\"base\":\"%s\",\"points\":%s}", base, pointsJson), roleKey);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, id from sys_role where role_key = ?
                """, uid, roleKey);
        return loginSession(username, PW);
    }

    protected String adminCookie() {
        ensureUser(ADMIN_USER, ADMIN_NICK, PW);
        grantAdminRole(ADMIN_USER);
        return loginSession(ADMIN_USER, PW);
    }

    protected String bizCookie() {
        return roleCookie(BIZ_USER, BIZ_NICK, "trail_biz_rl", "business",
                "[\"act:project.tab.all\"]", 1);
    }

    protected String financeCookie() {
        return roleCookie(FIN_USER, FIN_NICK, "trail_fin_rl", "finance",
                "[\"act:project.tab.all\"]", 1);
    }

    protected String pmCookie() {
        return roleCookie(PM_USER, PM_NICK, "trail_pm_rl", "pm",
                "[\"act:project.tab.pm\"]", 5);
    }

    protected String employeeCookie() {
        return roleCookie(EMP_USER, EMP_NICK, "trail_emp_rl", "employee", "[]", 5);
    }

    /** 供应商会话: 无角色, 主联系人挂载到账号 → RoleView.supplierSession 由 sid 认定。 */
    protected String supplierCookie(long supId) {
        Long uid = ensureUser(SUP_USER, SUP_NICK, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = ? and is_main = true", uid, supId);
        return loginSession(SUP_USER, PW);
    }

    protected String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(URI.create(rest.getRootUri() + path), HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected int trailCount() {
        Integer got = jdbc.queryForObject("select count(*) from biz_trail_record", Integer.class);
        return got == null ? 0 : got;
    }

    protected List<Map<String, Object>> trailRows() {
        return jdbc.queryForList("select id, kind, doc_type, doc_code, doc_version, project_code, "
                + "project_codes::text as project_codes, supplier_code, visibility, "
                + "occurred_on::text as occurred_on, action, source, actor_name, reason, payload::text as payload, "
                + "to_char(created_at at time zone 'Asia/Shanghai', 'yyyy-MM-dd HH24:MI:SS') as operated_at "
                + "from biz_trail_record order by id asc");
    }

    /** 常用单据桩: 客户结算 (客户侧) */
    protected TrailDocumentInput customerDoc(long id, String code, String projectCode, String projectName) {
        return new TrailDocumentInput("customer_settlement", id, code, 1, projectCode, projectName,
                SUP_CODE, "留痕供应商");
    }

    /** 常用单据桩: 结算申请 (执行侧, 指定供应商) */
    protected TrailDocumentInput applyDoc(long id, String code, String projectCode, String projectName,
            long supplierId) {
        return new TrailDocumentInput("settle_apply", id, code, 1, projectCode, projectName,
                "S-" + String.format("%04d", supplierId), "留痕供应商");
    }
}
