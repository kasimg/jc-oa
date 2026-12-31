package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.trail.TrailConstants;
import com.jc.oa.settle.SettleConstants;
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
 * 结算申请草稿仅保存人可见与可操作集成测试 (ADR-0022):
 * 覆盖读可见性 (含 admin 无豁免/供应商)、写归属闸 (提交/批提/草稿重提/删除)、
 * 旁路切断 (项目日志/业务留痕/历史计价台账 + 存量过滤)、催办与主数据删除排除草稿。
 */
public class SettleDraftOwnerOnlyTest extends SettleTestSupport {

    private static final String PW = "DraftOwn123";
    private static final String OWNER_USER = "draft_owner";
    private static final String OWNER_NAME = "草稿保存人";
    private static final String OTHER_USER = "draft_other";
    private static final String OTHER_NAME = "草稿旁观人";
    private static final String SUP_USER = "draft_sup";

    private long ownerId;
    private long projectId;

    @BeforeEach
    void seed() {
        ownerId = ensureUser(OWNER_USER, OWNER_NAME, PW);
        ensureUser(OTHER_USER, OTHER_NAME, PW);
        seedFullRole("draft_owner_role", OWNER_USER);
        seedFullRole("draft_other_role", OTHER_USER);
        jdbc.update("delete from pricing_history where project_code = 'PRJ-DRF'");
        jdbc.update("delete from hros_approval_form where ext::text like '%PRJ-DRF%' or ext::text like '%S-9171%'");
        insertSup(9171, "草稿测供应商", "张三", "4402****9171");
        projectId = insertProject(9171, "PRJ-DRF", "草稿测项目", OWNER_NAME, OWNER_NAME);
        jdbc.update("update prj_project set pms = ?::jsonb, biz_owners = ?::jsonb where id = ?",
                "[\"" + OWNER_NAME + "\",\"" + OTHER_NAME + "\"]",
                "[\"" + OWNER_NAME + "\",\"" + OTHER_NAME + "\"]", projectId);
        insertSupItem(9171, 9171, "内容审核", "条", "");
    }

    @Test
    @DisplayName("直接存草稿不写项目日志/历史计价台账/业务留痕, 且读面仅保存人可见 (admin/商务/供应商不可见)")
    void saveDraftCutsBypassesAndHidesFromOthers() {
        String ownerCookie = loginSession(OWNER_USER, PW);
        String otherCookie = loginSession(OTHER_USER, PW);
        String supCookie = supplierCookie();

        String created = postAs(ownerCookie, "/api/settle/create", Map.of(
                "proj", "PRJ-DRF", "sup", "S-9171", "month", "2026-11", "payMonth", "2026-11",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 10,
                        "price", 2, "amount", "", "bonus", 0, "note", "")),
                "asDraft", true));
        assertThat(code(created)).isEqualTo("OK");
        String applyCode = JsonPath.parse(created).read("$.data.id", String.class);

        // 三条旁路全部零写入
        assertThat(count("select count(*) from prj_change_log where project_id = ? and action = '存结算草稿'",
                projectId)).isZero();
        assertThat(count("select count(*) from biz_trail_record where doc_type = 'settle_apply' and doc_code = ?",
                applyCode)).isZero();
        assertThat(count("select count(*) from pricing_history where project_id = ? "
                + "and source_doc_kind = 'settle_apply' and source_doc_code = ?", projectId, applyCode)).isZero();

        // 读可见性: 本人可见, 他人/admin/供应商不可见
        assertThat(codesOf(getAs(ownerCookie, "/api/settleApplies"), "$.data.rows")).contains(applyCode);
        assertThat(codesOf(getAs(otherCookie, "/api/settleApplies"), "$.data.rows")).doesNotContain(applyCode);
        assertThat(codesOf(getAs(cookie, "/api/settleApplies"), "$.data.rows")).doesNotContain(applyCode);
        assertThat(codesOf(getAs(supCookie, "/api/settleApplies"), "$.data.rows")).doesNotContain(applyCode);
    }

    @Test
    @DisplayName("草稿写操作仅保存人本人: 非本人与 admin 调提交/批提/草稿重提/删除均回 STL-0001 且不泄单号")
    void draftWritesRequireOwnerNoAdminExemption() {
        String ownerCookie = loginSession(OWNER_USER, PW);
        String otherCookie = loginSession(OTHER_USER, PW);
        insertApply(9371, "SA-2611-DR1", 9171, "草稿测供应商", projectId, "2026-11",
                0, 1, "镇江嘉创", 3, "100", ownerId, OWNER_NAME);
        insertLine(9371, "内容审核", "条", "10", "10", "100", "0");

        for (String caller : List.of(otherCookie, cookie)) {
            assertThat(code(postAs(caller, "/api/settle/draft-submit", Map.of("id", "SA-2611-DR1"))))
                    .isEqualTo("STL-0001");
            String batchOut = postAs(caller, "/api/settle/draft-submit-batch",
                    Map.of("ids", List.of("SA-2611-DR1")));
            assertThat(code(batchOut)).isEqualTo("STL-0001");
            assertThat(message(batchOut)).doesNotContain("SA-2611-DR1").doesNotContain("草稿测供应商");
            assertThat(code(postAs(caller, "/api/settle/resubmit", Map.of("id", "SA-2611-DR1"))))
                    .isEqualTo("STL-0001");
            assertThat(code(postAs(caller, "/api/settle/draft-delete", Map.of("ids", List.of("SA-2611-DR1")))))
                    .isEqualTo("STL-0001");
        }
        assertThat(code(postAs(ownerCookie, "/api/settle/draft-delete", Map.of("ids", List.of("SA-2611-DR1")))))
                .isEqualTo("OK");
        assertThat(count("select count(*) from settle_apply where id = 9371")).isZero();
    }

    @Test
    @DisplayName("存量草稿/撤回旁路过滤: 时间轴新建草稿仅本人可见, 撤回仅内部可见, 历史计价台账过滤草稿行")
    void legacyTrailAndPricingHistoryFilterDrafts() {
        String ownerCookie = loginSession(OWNER_USER, PW);
        String otherCookie = loginSession(OTHER_USER, PW);
        String supCookie = supplierCookie();

        // 存量新建草稿留痕 (标 SUPPLIER) + 存量撤回留痕 (标 SUPPLIER) + 正常提交留痕 (标 SUPPLIER) + 悬空 ID 回落姓名
        insertTrail("SA-TR-01", "CREATE", ownerId, OWNER_NAME, "SUPPLIER", "", "草稿");
        insertTrail("SA-TR-02", "WITHDRAW", ownerId, OWNER_NAME, "SUPPLIER", "待商务审批", "草稿");
        insertTrail("SA-TR-03", "SUBMIT", ownerId, OWNER_NAME, "SUPPLIER", "", "待商务审批");
        insertTrail("SA-TR-04", "CREATE", 999999L, OWNER_NAME, "SUPPLIER", "", "草稿");

        assertThat(docCodesOf(getAs(ownerCookie, "/api/bizTimeline?project=PRJ-DRF")))
                .contains("SA-TR-01", "SA-TR-02", "SA-TR-03", "SA-TR-04");
        assertThat(docCodesOf(getAs(otherCookie, "/api/bizTimeline?project=PRJ-DRF")))
                .doesNotContain("SA-TR-01", "SA-TR-04").contains("SA-TR-02", "SA-TR-03");
        assertThat(docCodesOf(getAs(cookie, "/api/bizTimeline?project=PRJ-DRF")))
                .doesNotContain("SA-TR-01", "SA-TR-04").contains("SA-TR-02", "SA-TR-03");
        assertThat(docCodesOf(getAs(supCookie, "/api/bizTimeline?project=PRJ-DRF")))
                .doesNotContain("SA-TR-01", "SA-TR-02", "SA-TR-04").contains("SA-TR-03");
        // 双源校验: TrailConstants 草稿词值与 settle 域 SettleConstants.STATE_DRAFT 逐字一致
        assertThat(TrailConstants.STATUS_SETTLE_DRAFT).isEqualTo(SettleConstants.STATE_DRAFT);
        // 供应商会话调移动端 my-tasks 返回空桶
        Map<String, Object> tasks = JsonPath.parse(getAs(supCookie, "/api/settle/my-tasks")).read("$.data");
        assertThat((List<?>) tasks.get("pending")).isEmpty();
        assertThat((List<?>) tasks.get("mine")).isEmpty();

        // 存量历史计价台账草稿行过滤
        insertPricingHistory("SA-PH-01", 0, "CREATE");
        insertPricingHistory("SA-PH-02", 1, "SUBMIT");
        assertThat(sourceCodesOf(getAs(cookie, "/api/pricingHistory?project=PRJ-DRF")))
                .doesNotContain("SA-PH-01").contains("SA-PH-02");
    }

    @Test
    @DisplayName("撤回回草稿写入内部留痕不对供应商可见; 催办通知排除草稿; 主数据删除闸排除草稿")
    void withdrawTrailInternalOnlyAndUrgeDeleteIgnoreDrafts() {
        String ownerCookie = loginSession(OWNER_USER, PW);
        String supCookie = supplierCookie();

        // 仅草稿时催办报 STL-0029 (没有未完成申请)
        insertApply(9372, "SA-2611-DR2", 9171, "草稿测供应商", projectId, "2026-11",
                0, 1, "镇江嘉创", 3, "100", ownerId, OWNER_NAME);
        assertThat(code(post("/api/settle/urge-pm", Map.of("pm", OWNER_NAME, "month", "2026-11",
                "preview", true)))).isEqualTo("STL-0029");

        // 删除审批节点选商务总监 (bdirector), 兼容迁移库旧 role_key='business-director'
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        long bdirId = ensureUser("draft_bdir", "草稿测商务总监", PW);
        jdbc.update("delete from sys_user_role where user_id = ?", bdirId);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'bdirector'", bdirId);
        // 撤回待商务申请回草稿 → 留痕 visibility = INTERNAL, 供应商时间轴不可见
        insertApply(9373, "SA-2611-WD1", 9171, "草稿测供应商", projectId, "2026-11",
                1, 1, "镇江嘉创", 3, "200", ownerId, OWNER_NAME);
        assertThat(code(postAs(ownerCookie, "/api/settle/withdraw", Map.of("id", "SA-2611-WD1")))).isEqualTo("OK");
        String vis = jdbc.queryForObject("""
                select visibility from biz_trail_record
                where doc_type = 'settle_apply' and doc_code = 'SA-2611-WD1' and action = 'WITHDRAW'
                """, String.class);
        assertThat(vis).isEqualTo("INTERNAL");
        assertThat(docCodesOf(getAs(supCookie, "/api/bizTimeline?project=PRJ-DRF")))
                .doesNotContain("SA-2611-WD1");

        // 项目/供应商删除引用查询均排除草稿 (此时项目下有两张草稿 DR2 与已撤回的 WD1)
        jdbc.update("update prj_project set status = 6 where id = ?", projectId);
        jdbc.update("update sup_supplier set status = 1 where id = 9171");
        assertThat(code(post("/api/project/delete-apply", Map.of("id", "PRJ-DRF", "reason", "仅草稿测")))).isEqualTo("OK");
        assertThat(code(post("/api/supplier/delete-apply", Map.of("id", "S-9171", "reason", "仅草稿测")))).isEqualTo("OK");
    }

    private void insertTrail(String code, String action, long actorId, String actorName,
            String visibility, String fromStatus, String toStatus) {
        jdbc.update("""
                insert into biz_trail_record (kind, doc_type, doc_id, doc_code, doc_version,
                    project_code, project_name, project_codes, supplier_code, supplier_name,
                    visibility, occurred_on, action, source, actor_id, actor_name, reason, payload)
                values ('STATUS_CHANGE', 'settle_apply', 1, ?, 1, 'PRJ-DRF', '草稿测项目',
                    '["PRJ-DRF"]'::jsonb, 'S-9171', '草稿测供应商', ?, current_date, ?, 'USER',
                    ?, ?, '', jsonb_build_object('fromStatus', ?::text, 'toStatus', ?::text))
                """, code, visibility, action, actorId, actorName, fromStatus, toStatus);
    }

    private void insertPricingHistory(String code, int status, String event) {
        jdbc.update("""
                insert into pricing_history (side, entry_kind, biz_date, project_id, project_code,
                    project_name, supplier_id, supplier_name, source_doc_kind, source_doc_id,
                    source_doc_code, source_line_ref, source_version, snapshot, calc_basis,
                    missing, dedup_key)
                values ('execution', 'execution_settlement', current_date, ?, 'PRJ-DRF',
                    '草稿测项目', 9171, '草稿测供应商', 'settle_apply', ?, ?, 'sal:1', 1,
                    jsonb_build_object('status', ?::int, 'event', ?::text), '{}'::jsonb, '[]'::jsonb, ?)
                """, projectId, 9900 + status, code, status, event, "test:" + code + ":" + status);
    }

    private void seedFullRole(String roleKey, String username) {
        jdbc.update("delete from sys_user_role where role_id in (select id from sys_role where role_key = ?)",
                roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 995, 1, 0, false)", roleKey, roleKey);
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                select 'sysadmin.role', r.id,
                    ('{"base":"pm","points":["act:settle.apply","act:settle.bizApprove","act:settle.reject",'
                    || '"act:project.tab.pm","act:project.tab.biz","act:settle.record.all"]}')::jsonb
                from sys_role r where r.role_key = ?
                """, roleKey);
        jdbc.update("delete from sys_user_role where user_id = (select id from sys_user where username = ?)",
                username);
        jdbc.update("insert into sys_user_role (user_id, role_id) select u.id, r.id from sys_user u, sys_role r "
                + "where u.username = ? and r.role_key = ?", username, roleKey);
    }

    private String supplierCookie() {
        long uid = ensureUser(SUP_USER, "草稿测供应商账号", PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'supplier'", uid);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9171 and is_main = true", uid);
        return loginSession(SUP_USER, PW);
    }

    private String getAs(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private int count(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }

    @SuppressWarnings("unchecked")
    private static List<String> codesOf(String body, String path) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read(path);
        return rows.stream().map(r -> (String) r.get("id")).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> docCodesOf(String body) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream().map(r -> (String) r.get("docCode")).toList();
    }

    @SuppressWarnings("unchecked")
    private static List<String> sourceCodesOf(String body) {
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows");
        return rows.stream().map(r -> (String) r.get("sourceDocCode")).toList();
    }
}
