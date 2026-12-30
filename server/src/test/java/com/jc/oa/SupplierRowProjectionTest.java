package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.supplier.mapping.SupplierMapping;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商会话行投影 (计划档 §3.3 / R1–R3 / J1–J4):
 * suppliers 自看行审阅人/留痕操作人改「我方」、审批账号清空;
 * projects 自看行只留本家 parties/daily 与公开字段, 其余置空/空数组/0;
 * 非供应商回归原样; 两接口负面禁泄。
 */
class SupplierRowProjectionTest extends ProjectTestSupport {

    private static final String PASSWORD = "RowProj123";
    private static final String OTHER_SUP_NAME = "别家供应商";
    private long ownSup;
    private long otherSup;
    private String ownCode;
    private String otherCode;
    private static final String PROJECT_CODE = "SRP-PRJ-1";
    private static final String REVIEWER_NAME = "内部审批人甲";
    private static final String CUSTOMER_NAME = "投影客户全称";
    private static final String CUSTOMER_SHORT = "投影客户简称";
    private static final String CONTACT_NAME = "内部客户对接人己";

    private String supplierCookie;
    private long projectId;

    @BeforeEach
    void seedRowProjectionFixtures() {
        // 留痕是 append-only 表不能删: 每例用全新供应商 id 隔离 (新 id 无历史留痕)
        ownSup = jdbc.queryForObject("select coalesce(max(id), 9200) + 1 from sup_supplier", Long.class);
        otherSup = ownSup + 1;
        ownCode = SupplierMapping.code(ownSup);
        otherCode = SupplierMapping.code(otherSup);
        String account = "s" + ownSup;
        seedSupplierFixtures();
        seedProjectFixtures();
        ensureUser(account, "本家门户账号", PASSWORD);
        jdbc.update("update sys_user set user_type = 1 where username = ?", account);
        supplierCookie = loginSession(account, PASSWORD);
    }

    @Test
    @DisplayName("R1 供应商 GET suppliers 自己行: reviewedBy/who 非空=我方, reviewedByAcct 空, 空值保持空")
    @SuppressWarnings("unchecked")
    void r1SupplierSelfSuppliersProjectsReviewerAndLogWho() {
        Map<String, Object> row = supplierRowAs(supplierCookie, ownCode);
        List<Map<String, Object>> reqs = (List<Map<String, Object>>) row.get("changeReqs");
        assertThat(reqs).hasSize(2);
        Map<String, Object> reviewed = requestById(reqs, "SRP-REQ-1");
        assertThat(reviewed).containsEntry("at", "2026-09-01 10:00:00")
                .containsEntry("by", "供应商发起").containsEntry("state", "已驳回")
                .containsEntry("reviewedBy", "我方").containsEntry("reviewedByAcct", "")
                .containsEntry("reviewedAt", "2026-09-02 11:30:00")
                .containsEntry("rejectNote", "资料不清晰");
        assertThat((List<Map<String, Object>>) reviewed.get("fields")).containsExactly(
                Map.of("k", "name", "label", "企业名称", "from", "旧名", "to", "新名"));
        Map<String, Object> pending = requestById(reqs, "SRP-REQ-2");
        assertThat(pending).containsEntry("reviewedBy", "").containsEntry("reviewedByAcct", "")
                .containsEntry("reviewedAt", "").containsEntry("rejectNote", "")
                .containsEntry("state", "待商务确认");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs).hasSize(2);
        assertThat(logs.get(0)).containsEntry("at", "2026-09-04 09:00:00")
                .containsEntry("who", "").containsEntry("field", "状态")
                .containsEntry("from", "启用").containsEntry("to", "停用");
        assertThat(logs.get(1)).containsEntry("at", "2026-09-03 09:00:00")
                .containsEntry("who", "我方").containsEntry("field", "联系人")
                .containsEntry("from", "甲").containsEntry("to", "乙");
    }

    @Test
    @DisplayName("R2 非供应商 GET suppliers 回归: 内部审批人姓名/账号与留痕昵称原样")
    @SuppressWarnings("unchecked")
    void r2NonSupplierSuppliersStayVerbatim() {
        Map<String, Object> row = supplierRowAs(cookie, ownCode);
        List<Map<String, Object>> reqs = (List<Map<String, Object>>) row.get("changeReqs");
        assertThat(requestById(reqs, "SRP-REQ-1"))
                .containsEntry("reviewedBy", REVIEWER_NAME)
                .containsEntry("reviewedByAcct", SMOKE_USER)
                .containsEntry("rejectNote", "资料不清晰");
        assertThat(requestById(reqs, "SRP-REQ-2"))
                .containsEntry("reviewedBy", "").containsEntry("reviewedByAcct", "");
        assertThat((List<Map<String, Object>>) row.get("logs")).element(1)
                .satisfies(log -> assertThat(log).containsEntry("who", SMOKE_NAME));
        assertThat(supplierRowAs(cookie, otherCode)).containsEntry("name", OTHER_SUP_NAME + otherSup);
    }

    @Test
    @DisplayName("R3 ✗ 供应商 GET suppliers 回包不得出现内部审批人名/账号/别家供应商")
    void r3SupplierSuppliersNeverLeaksInternalReviewerOrOtherSupplier() {
        String raw = raw(supplierCookie, "/api/suppliers");
        assertThat(raw).doesNotContain(REVIEWER_NAME).doesNotContain(SMOKE_NAME)
                .doesNotContain(SMOKE_USER).doesNotContain(OTHER_SUP_NAME)
                .doesNotContain(otherCode).contains("我方");
    }

    @Test
    @DisplayName("J1 供应商 GET projects: 只留公开字段与本家 parties/daily")
    @SuppressWarnings("unchecked")
    void j1SupplierProjectKeepsWhitelistOwnPartiesAndOwnDaily() {
        Map<String, Object> row = supplierProjectRow(supplierCookie, "projects");
        assertThat(row).containsEntry("id", PROJECT_CODE).containsEntry("name", "供应商行投影项目")
                .containsEntry("pm", "管理员").containsEntry("state", "执行中")
                .containsEntry("started", "2026-09-01").containsEntry("deadline", "2026-12-31")
                .containsEntry("deletePending", false);
        List<Map<String, Object>> parties = (List<Map<String, Object>>) row.get("parties");
        assertThat(parties).hasSize(1);
        assertThat(parties.get(0)).containsEntry("sup", ownCode);
        assertThat((List<?>) parties.get(0).get("items")).isNotEmpty();
        List<Map<String, Object>> daily = (List<Map<String, Object>>) row.get("daily");
        assertThat(daily).hasSize(1);
        assertThat(daily.get(0)).containsEntry("sup", ownCode).containsEntry("date", "2026-09-06");
    }

    @Test
    @DisplayName("J2 供应商 GET projects 非白名单字段置空/空数组/0")
    @SuppressWarnings("unchecked")
    void j2SupplierProjectClearsNonWhitelistFields() {
        Map<String, Object> row = supplierProjectRow(supplierCookie, "projects");
        assertThat(row).containsEntry("customer", "").containsEntry("customerShort", "")
                .containsEntry("customerStageId", "").containsEntry("customerStageName", "")
                .containsEntry("bizOwner", "")
                .containsEntry("createdBy", "").containsEntry("createdAt", "")
                .containsEntry("insiders", 0);
        assertThat(row.get("accuracy")).isIn(null, "");
        assertThat(row.get("customerName")).isIn(null, "");
        assertThat(row.get("ar")).isIn(null, "");
        for (String key : List.of("pricing", "lines", "pricingRows", "logs", "pricingLogs",
                "dailyLogs", "urges", "members", "pms", "bizOwners", "assistants",
                "customerContacts", "customerStageIds", "customerStageNames", "stages", "tags")) {
            assertThat((List<Object>) row.get(key)).as(key).isEmpty();
        }
    }

    @Test
    @DisplayName("J3 非供应商 GET projects 回归: 内部字段/两家 parties/daily/日志字段原样")
    @SuppressWarnings("unchecked")
    void j3NonSupplierProjectsStayVerbatim() {
        Map<String, Object> row = projectRow(PROJECT_CODE);
        assertThat(row).containsEntry("id", PROJECT_CODE).containsEntry("pm", "管理员")
                .containsEntry("state", "执行中").containsEntry("customer", "91889999")
                .containsEntry("customerName", CUSTOMER_NAME).containsEntry("customerShort", CUSTOMER_SHORT)
                .containsEntry("deadline", "2026-12-31").containsEntry("createdBy", SMOKE_NAME)
                .containsEntry("insiders", 2).containsEntry("accuracy", 98.5)
                .containsEntry("bizOwner", "内部商务丁");
        assertThat(row.get("ar")).isNull();
        assertThat((List<Object>) row.get("members")).containsExactly("内部成员乙");
        assertThat((List<Object>) row.get("assistants")).containsExactly("内部助理丙");
        assertThat((List<Object>) row.get("pms")).contains("内部负责人甲");
        assertThat((List<Object>) row.get("bizOwners")).containsExactly("内部商务丁");
        assertThat((List<Object>) row.get("customerContacts")).hasSize(1);
        assertThat((List<Object>) row.get("parties")).hasSize(2);
        assertThat((List<Object>) row.get("daily")).hasSize(2);
        assertThat((List<Object>) row.get("tags")).containsExactly("重点项目");
        assertThat((List<Object>) row.get("stages")).containsExactly("标注");
        assertThat((List<Object>) row.get("pricing")).isNotEmpty();
        assertThat((List<Object>) row.get("lines")).isNotEmpty();
        assertThat((List<Object>) row.get("pricingRows")).isNotEmpty();
        assertThat((List<Object>) row.get("customerStageIds")).containsExactly("9611001");
    }

    @Test
    @DisplayName("J4/R4 ✗ 供应商读 projects 两轨不得含别家供应商/内部成员/内部日志/对接人")
    void j4SupplierProjectNeverLeaksOtherSupplierOrInternalData() {
        String listRaw = raw(supplierCookie, "/api/projects");
        assertThat(listRaw).doesNotContain(otherCode).doesNotContain(OTHER_SUP_NAME)
                .doesNotContain("内部成员乙").doesNotContain("内部助理丙")
                .doesNotContain("内部负责人甲").doesNotContain("内部商务丁")
                .doesNotContain(CONTACT_NAME).doesNotContain(CUSTOMER_NAME)
                .doesNotContain(CUSTOMER_SHORT).doesNotContain(SMOKE_USER).doesNotContain(SMOKE_NAME);
        String detailRaw = raw(supplierCookie, "/api/project/" + PROJECT_CODE);
        assertThat(detailRaw).doesNotContain("内部日志详情禁泄漏")
                .doesNotContain("向别家供应商催办").doesNotContain(otherCode)
                .doesNotContain("内部成员乙").doesNotContain("内部助理丙")
                .doesNotContain("内部负责人甲").doesNotContain("内部商务丁");
        Map<String, Object> detail = firstRow(detailRaw);
        assertThat((List<?>) detail.get("logs")).isEmpty();
        assertThat((List<?>) detail.get("pricingLogs")).isEmpty();
        assertThat((List<?>) detail.get("dailyLogs")).isEmpty();
        assertThat((List<?>) detail.get("urges")).isEmpty();
    }

    // ---- 夹具
    private void seedSupplierFixtures() {
        jdbc.update("delete from sup_change_req where code in ('SRP-REQ-1', 'SRP-REQ-2')");
        insertSupplier(ownSup, "本家投影供应商" + ownSup);
        insertSupplier(otherSup, OTHER_SUP_NAME + otherSup);
        jdbc.update("""
                insert into sup_change_req (code, supplier_id, state, fields, payload, note,
                    initiated_by, initiated_at, reviewed_by, reviewer_id, reviewed_at)
                values ('SRP-REQ-1', ?, '已驳回',
                    '[{"k":"name","label":"企业名称","from":"旧名","to":"新名"}]'::jsonb,
                    '{}'::jsonb, '资料不清晰', '供应商发起', TIMESTAMP '2026-09-01 10:00:00',
                    ?, ?, TIMESTAMP '2026-09-02 11:30:00'),
                       ('SRP-REQ-2', ?, '待商务确认', '[{"k":"phone","label":"电话","from":"1","to":"2"}]'::jsonb,
                    '{}'::jsonb, null, '供应商发起', TIMESTAMP '2026-09-02 10:00:00', null, null, null)
                """, ownSup, REVIEWER_NAME, smokeUserId, ownSup);
        jdbc.update("""
                insert into sup_change_log (supplier_id, field_key, old_value, new_value, created_by, created_at)
                values (?, '状态', '启用', '停用', null, TIMESTAMP '2026-09-04 09:00:00'),
                       (?, '联系人', '甲', '乙', ?, TIMESTAMP '2026-09-03 09:00:00')
                """, ownSup, ownSup, smokeUserId);
    }

    private void seedProjectFixtures() {
        seedCustomerAndContact();
        List<Long> oldIds = jdbc.queryForList(
                "select id from prj_project where code = ?", Long.class, PROJECT_CODE);
        for (Long id : oldIds) {
            // 留痕 (daily_report_log/prj_change_log) 是 append-only 表不能删; 重建项目拿新 id, 旧留痕不串行
            jdbc.update("delete from daily_report where project_id = ?", id);
            jdbc.update("delete from prj_pricing where project_id = ?", id);
            jdbc.update("delete from prj_pricing_line where project_id = ?", id);
            jdbc.update("delete from prj_project where id = ?", id);
        }
        insertProject(PROJECT_CODE, "供应商行投影项目", 1, 91889999L);
        projectId = jdbc.queryForObject(
                "select id from prj_project where code = ?", Long.class, PROJECT_CODE);
        jdbc.update("""
                update prj_project set end_on = DATE '2026-12-31', accuracy = 98.5,
                    ar_price = 50000, acceptance_stages = '["标注"]'::jsonb,
                    tags = '["重点项目"]'::jsonb, members = '["内部成员乙"]'::jsonb,
                    assistants = '["内部助理丙"]'::jsonb, pms = '["管理员","内部负责人甲"]'::jsonb,
                    biz_owners = '["内部商务丁"]'::jsonb, biz_owner = '内部商务丁',
                    created_by = ?, customer_contacts = '["961199"]'::jsonb,
                    customer_stage_id = 9611001, customer_stage_ids = '["9611001"]'::jsonb
                where id = ?
                """, smokeUserId, projectId);
        insertSelfItem(projectId, "语音转写", "条", "标注");
        insertPartyItem(projectId, ownSup, "语音转写", "条", "标注", "0.8", "10", "[]");
        insertPartyItem(projectId, otherSup, "语音转写", "条", "标注", "0.9", "20", "[]");
        insertDaily(projectId, ownSup, "2026-09-06", "{\"quality\":97}", "{\"标注\":9}");
        insertDaily(projectId, otherSup, "2026-09-05", "{\"quality\":96}", "{\"标注\":8}");
        insertLog(projectId, "状态推进", null, null, null, "内部日志详情禁泄漏", "2026-09-01 09:00:00");
        insertLog(projectId, "催办", otherCode, null, null, "向别家供应商催办", "2026-09-02 09:30:00");
    }

    private void seedCustomerAndContact() {
        jdbc.update("delete from cus_customer where id = 91889999");
        jdbc.update("""
                insert into cus_customer (id, name, short_name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91889999, ?, ?, 'SRP-C1', 0, '管理员', '管理员')
                """, CUSTOMER_NAME, CUSTOMER_SHORT);
        jdbc.update("delete from cus_customer_contact where id = 961199");
        jdbc.update("""
                insert into cus_customer_contact (id, customer_id, name)
                OVERRIDING SYSTEM VALUE values (961199, 91889999, ?)
                """, CONTACT_NAME);
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> supplierRowAs(String session, String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rowsRaw(session, "suppliers");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> supplierProjectRow(String session, String key) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rowsRaw(session, key);
        return rows.stream().filter(r -> PROJECT_CODE.equals(r.get("id"))).findFirst().orElseThrow();
    }

    private Map<String, Object> requestById(List<Map<String, Object>> reqs, String id) {
        return reqs.stream().filter(r -> id.equals(r.get("id"))).findFirst().orElseThrow();
    }

    private Object rowsRaw(String session, String key) {
        ResponseEntity<String> resp = rest.exchange("/api/" + key, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return JsonPath.parse(resp.getBody()).read("$.data['rows']", Object.class);
    }

    private String raw(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> firstRow(String json) {
        List<Map<String, Object>> rows = JsonPath.parse(json).read("$.data.rows", List.class);
        assertThat(rows).hasSize(1);
        return rows.get(0);
    }
}
