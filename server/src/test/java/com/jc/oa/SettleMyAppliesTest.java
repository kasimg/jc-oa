package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 切片 1 · 结算记录按发起人隔离的服务端读口 (GET /api/mySettleApplies) 与认人判据同源:
 * 计划 §3.1 例表逐行落断言 —— PM (仅商务格) 的 mine/pending 并集 / admin 三标签 / 供应商会话
 * 整键不发 / 历史 created_by 空走姓名兜底 / 同名不同 id 不互看 / 待财务无点不进 pending /
 * my-tasks mine 桶同源 / 撤回本人闸 id 优先; 原 /api/settleApplies 响应零变化
 * (admin 两读口行集逐字节相等)。
 */
public class SettleMyAppliesTest extends SettleTestSupport {

    private static final String PW = "MyApplies123";
    private static final String PM_USER = "settle_my_pm";
    private static final String PM_NAME = "练菲菲";
    private static final String PM_STALE_NAME = "练菲菲旧名";
    private static final String OTHER_USER = "settle_my_other";
    private static final String OTHER_NAME = "王文俊";
    private static final String DUP_USER = "settle_my_pm_dup";
    private static final String OUTSIDER = "王强";
    private static final String PM_ROLE = "settle_my_pm_role";
    private static final String SUP_USER = "settle_my_sup";
    private static final String SUP_NAME = "隔离测供应商联系人";

    private long pmId;
    private long otherId;
    private long dupId;
    private long projectA;
    private long projectB;

    @BeforeEach
    void seedExampleRows() {
        pmId = ensureUser(PM_USER, PM_NAME, PW);
        otherId = ensureUser(OTHER_USER, OTHER_NAME, PW);
        dupId = ensureUser(DUP_USER, PM_NAME, PW);
        seedPmRole();
        insertSup(9101, "隔离测供应商", "桩联系人", "4402****9101");
        projectA = insertProject(9102, "PRJ-MY-A", "隔离测项目甲", PM_NAME, PM_NAME);
        projectB = insertProject(9103, "PRJ-MY-B", "隔离测项目乙", SMOKE_NAME, OUTSIDER);
        apply(9301, "SA-2610-001", projectA, 0, pmId, PM_NAME);       // 我发起的: 草稿
        apply(9302, "SA-2610-002", projectA, 1, pmId, PM_STALE_NAME); // 我发起的+待我处理 (姓名快照陈旧)
        apply(9303, "SA-2610-003", projectA, 6, otherId, OTHER_NAME); // 别人已回退: 不串
        apply(9304, "SA-2610-004", projectA, 1, otherId, OTHER_NAME); // 待我处理 (项目商务负责人)
        apply(9305, "SA-2610-005", projectB, 1, otherId, OTHER_NAME); // 别人项目: 不串
        apply(9306, "SA-2610-006", projectA, 4, otherId, OTHER_NAME); // 待财务: PM 无点
        apply(9307, "SA-2610-007", projectA, 5, null, PM_NAME);       // 历史行: 姓名兜底
        apply(9308, "SA-2610-008", projectA, 0, null, OTHER_NAME);    // 历史行别人名: 不串
        apply(9309, "SA-2610-009", projectA, 0, otherId, PM_NAME);    // id 优先: 陈姓名不算
        apply(9310, "SA-2610-010", projectA, 0, dupId, PM_NAME);      // 同名不同 id: 不串
    }

    // ---------------------------------------------------------------- 新读口四视角

    @Test
    @DisplayName("PM 视角: 缺省无 tab 视同 mine (App 兼容) = 我发起的行; mine/pending 单号桶照旧; 同名不同 id 不串")
    @SuppressWarnings("unchecked")
    void pmDefaultTabIsMine() {
        String pmCookie = loginSession(PM_USER, PW);
        Map<String, Object> data = JsonPath.parse(get("/api/mySettleApplies", pmCookie)).read("$.data");
        assertThat(codesOf(data.get("rows"), "id")).containsExactly(
                "SA-2610-007", "SA-2610-002", "SA-2610-001");
        assertThat((List<String>) data.get("mine")).containsExactly(
                "SA-2610-007", "SA-2610-002", "SA-2610-001");
        assertThat((List<String>) data.get("pending")).containsExactly("SA-2610-004", "SA-2610-002");
        assertThat(data.get("allVisible")).isEqualTo(false);
        Map<String, Object> legacy = ((List<Map<String, Object>>) data.get("rows")).get(0);
        assertThat(legacy).containsEntry("state", "已结算").containsEntry("pm", PM_NAME);
        // tab=mine 与缺省同口径
        Map<String, Object> mineTab = JsonPath.parse(get("/api/mySettleApplies?tab=mine", pmCookie)).read("$.data");
        assertThat(mineTab.get("rows")).isEqualTo(data.get("rows"));
        // tab=pending = 当前身份有审批资格的行 (原 approveActionsOf 非空)
        Map<String, Object> pendingTab = JsonPath.parse(get("/api/mySettleApplies?tab=pending", pmCookie))
                .read("$.data");
        assertThat(codesOf(pendingTab.get("rows"), "id")).containsExactly("SA-2610-004", "SA-2610-002");
        assertThat((List<String>) pendingTab.get("pending")).containsExactly("SA-2610-004", "SA-2610-002");
        // S4: 三签响应均带 biz 单号桶 (ADR-0022: 排除他人草稿 008/009/010, 保留本人草稿 001 及非草稿)
        List<String> pmBiz = List.of("SA-2610-007",
                "SA-2610-006", "SA-2610-004", "SA-2610-003", "SA-2610-002", "SA-2610-001");
        assertThat((List<String>) data.get("biz")).containsExactlyElementsOf(pmBiz);
        assertThat((List<String>) mineTab.get("biz")).containsExactlyElementsOf(pmBiz);
        assertThat((List<String>) pendingTab.get("biz")).containsExactlyElementsOf(pmBiz);
    }

    @Test
    @DisplayName("mine 签悬空回落: created_by=1 (查无账号) 走 initiator_name 姓名兜底; 账号在册只认 id")
    @SuppressWarnings("unchecked")
    void mineTabFallsBackToNameForDanglingCreatedBy() {
        apply(9312, "SA-2610-012", projectA, 0, 1L, PM_NAME);      // 悬空 id + 本人名 → 姓名兜底命中
        apply(9313, "SA-2610-013", projectA, 0, 1L, OTHER_NAME);    // 悬空 id + 他人名 → 不串
        Map<String, Object> data = JsonPath.parse(
                get("/api/mySettleApplies?tab=mine", loginSession(PM_USER, PW))).read("$.data");
        assertThat(codesOf(data.get("rows"), "id")).containsExactly(
                "SA-2610-012", "SA-2610-007", "SA-2610-002", "SA-2610-001");
        assertThat((List<String>) data.get("mine")).containsExactly(
                "SA-2610-012", "SA-2610-007", "SA-2610-002", "SA-2610-001");
        assertThat((List<String>) data.get("mine")).doesNotContain("SA-2610-013");
    }

    @Test
    @DisplayName("all 签需 act:settle.record.all: 无点 PM 报 STL-0037; 未知 tab 报 STL-0038; admin tab=all 全量")
    @SuppressWarnings("unchecked")
    void allTabGateAndInvalidTab() {
        String pmCookie = loginSession(PM_USER, PW);
        assertThat(code(get("/api/mySettleApplies?tab=all", pmCookie))).isEqualTo("STL-0037");
        assertThat(code(get("/api/mySettleApplies?tab=xx", pmCookie))).isEqualTo("STL-0038");
        Map<String, Object> data = JsonPath.parse(get("/api/mySettleApplies?tab=all")).read("$.data");
        // ADR-0022: admin 无豁免, tab=all 不含任何人草稿 (001/008/009/010 均过滤)
        assertThat(codesOf(data.get("rows"), "id")).hasSize(6).containsExactly(
                "SA-2610-007", "SA-2610-006", "SA-2610-005", "SA-2610-004", "SA-2610-003", "SA-2610-002");
        assertThat(data.get("allVisible")).isEqualTo(true);
        // 待财务行是否进 pending 取决于 admin 载体点 (auth.sql 装载与否), 其余固定不进
        assertThat((List<String>) data.get("pending"))
                .contains("SA-2610-005", "SA-2610-004", "SA-2610-002")
                .doesNotContain("SA-2610-001", "SA-2610-003", "SA-2610-007", "SA-2610-008",
                        "SA-2610-009", "SA-2610-010");
        // S4: admin (无商务名单) tab=all 的 biz 桶为空, 不因全量行而改写名单口径
        assertThat((List<String>) data.get("biz")).isEmpty();
        // admin tab=all 与旧读口 settleApplies 行集逐字节一致
        List<Map<String, Object>> oldRows = JsonPath.parse(get("/api/settleApplies")).read("$.data.rows");
        assertThat(oldRows).isEqualTo(data.get("rows"));
        assertThat(JsonPath.<Map<String, Object>>read(get("/api/settleApplies"), "$.data.hiddenColumns"))
                .isEqualTo(data.get("hiddenColumns"));
    }

    @Test
    @DisplayName("供应商会话: 新读口 rows=null 且单号桶清空 (denyBases=supplier); 原口仍按自域滤行")
    @SuppressWarnings("unchecked")
    void supplierSessionGetsNoRowsOnTheNewEndpoint() {
        String supCookie = supplierCookie();
        Map<String, Object> data = JsonPath.parse(get("/api/mySettleApplies", supCookie)).read("$.data");
        assertThat(data.get("rows")).isNull();
        assertThat((List<String>) data.get("mine")).isEmpty();
        assertThat((List<String>) data.get("pending")).isEmpty();
        assertThat((List<String>) data.get("biz")).isEmpty();
        assertThat(data.get("allVisible")).isEqualTo(false);
        // S7: 供应商会话 tab=biz 同样整键不发, biz 回 []
        Map<String, Object> bizData = JsonPath.parse(get("/api/mySettleApplies?tab=biz", supCookie))
                .read("$.data");
        assertThat(bizData.get("rows")).isNull();
        assertThat((List<String>) bizData.get("biz")).isEmpty();
        List<Map<String, Object>> oldRows =
                JsonPath.parse(get("/api/settleApplies", supCookie)).read("$.data.rows");
        // ADR-0022: 供应商会话不返回草稿 (排除 001/008/009/010, 仅保留 6 行非草稿)
        assertThat(oldRows).hasSize(6).allSatisfy(r -> assertThat(r).containsEntry("sup", "S-9101"));
    }

    @Test
    @DisplayName("my-tasks mine 桶同源: 账号 id 优先, created_by 空才回落姓名; 同名不同 id 不串")
    void myTasksMineBucketSharesInitiatorJudgement() {
        Map<String, Object> data = JsonPath.parse(get("/api/settle/my-tasks", loginSession(PM_USER, PW)))
                .read("$.data");
        assertThat(codesOf(data.get("mine"), "code")).containsExactly(
                "SA-2610-007", "SA-2610-002", "SA-2610-001");
        assertThat(codesOf(data.get("pending"), "code")).containsExactly("SA-2610-004", "SA-2610-002");
    }

    @Test
    @DisplayName("撤回本人闸 id 优先: 本人账号+旧名可撤; 别人账号+本人名 STL-0001 且状态不动")
    void withdrawUsesTheAccountIdFirst() {
        apply(9311, "SA-2610-011", projectA, 1, otherId, PM_NAME);
        String pmCookie = loginSession(PM_USER, PW);
        assertThat(code(postAs(pmCookie, "/api/settle/withdraw", Map.of("id", "SA-2610-002")))).isEqualTo("OK");
        assertThat(statusOf("SA-2610-002")).isZero();
        assertThat(code(postAs(pmCookie, "/api/settle/withdraw", Map.of("id", "SA-2610-011")))).isEqualTo("STL-0001");
        assertThat(statusOf("SA-2610-011")).isEqualTo(1);
    }

    // ---------------------------------------------------------------- 商务签 (S1-S8)

    @Test
    @DisplayName("S1 全状态: 项目甲 biz_owners 含 PM, 七态申请 tab=biz 全出 (code DESC), biz 桶含全单号")
    @SuppressWarnings("unchecked")
    void bizTabCoversAllSevenStates() {
        apply(9311, "SA-2610-011", projectA, 2, otherId, OTHER_NAME);
        apply(9312, "SA-2610-012", projectA, 3, otherId, OTHER_NAME);
        Map<String, Object> data = JsonPath.parse(get("/api/mySettleApplies?tab=biz", loginSession(PM_USER, PW)))
                .read("$.data");
        List<String> expect = List.of("SA-2610-012", "SA-2610-011",
                "SA-2610-007", "SA-2610-006", "SA-2610-004", "SA-2610-003",
                "SA-2610-002", "SA-2610-001");
        assertThat(codesOf(data.get("rows"), "id")).containsExactlyElementsOf(expect);
        assertThat((List<String>) data.get("biz")).containsExactlyElementsOf(expect);
    }

    @Test
    @DisplayName("S2 单值兼容列: 项目 biz_owners 不含 PM、biz_owner 单值=PM → tab=biz 与 biz 桶命中")
    @SuppressWarnings("unchecked")
    void bizTabHonoursLegacySingleOwner() {
        // V178 库 CHECK 要求 biz_owners 非空, 此处 projectB 名册只剩王强, PM 只能从单值列命中
        jdbc.update("update prj_project set biz_owner = ? where id = ?", PM_NAME, projectB);
        Map<String, Object> data = JsonPath.parse(get("/api/mySettleApplies?tab=biz", loginSession(PM_USER, PW)))
                .read("$.data");
        assertThat(codesOf(data.get("rows"), "id")).contains("SA-2610-005");
        assertThat((List<String>) data.get("biz")).contains("SA-2610-005");
    }

    @Test
    @DisplayName("S3/S6 无负责项目与非名单: 无点账号王文俊 (项目甲发起人) tab=biz 200 空态, 项目甲不进 biz 桶")
    @SuppressWarnings("unchecked")
    void bizTabEmptyWhenNotInOwnersList() {
        String otherCookie = loginSession(OTHER_USER, PW);
        Map<String, Object> data = JsonPath.parse(get("/api/mySettleApplies?tab=biz", otherCookie)).read("$.data");
        assertThat((List<?>) data.get("rows")).isEmpty();
        assertThat((List<?>) data.get("biz")).isEmpty();
        Map<String, Object> mine = JsonPath.parse(get("/api/mySettleApplies?tab=mine", otherCookie)).read("$.data");
        assertThat((List<String>) mine.get("biz")).doesNotContain("SA-2610-003", "SA-2610-004");
    }

    @Test
    @DisplayName("S5 admin 严格: 未挂名单 tab=biz 空; 挂到项目甲后仅出项目甲行 (不做管理员豁免)")
    @SuppressWarnings("unchecked")
    void adminBizTabHasNoExemption() {
        Map<String, Object> before = JsonPath.parse(get("/api/mySettleApplies?tab=biz")).read("$.data");
        assertThat((List<?>) before.get("rows")).isEmpty();
        assertThat((List<?>) before.get("biz")).isEmpty();
        jdbc.update("update prj_project set biz_owners = biz_owners || to_jsonb(?::text) where id = ?",
                SMOKE_NAME, projectA);
        Map<String, Object> after = JsonPath.parse(get("/api/mySettleApplies?tab=biz")).read("$.data");
        // ADR-0022: admin 无豁免, 即使挂进商务名单也不可见他人草稿 (001/008/009/010)
        assertThat(codesOf(after.get("rows"), "id")).containsExactly(
                "SA-2610-007", "SA-2610-006", "SA-2610-004", "SA-2610-003", "SA-2610-002");
    }

    // ---------------------------------------------------------------- 夹具

    /** 建 PM 角色 (base=pm/mine, 持 apply+bizApprove+reject; 无总经办/财务点) 并挂 PM 账号 */
    private void seedPmRole() {
        jdbc.update("delete from sys_user_role where role_id in "
                + "(select id from sys_role where role_key = ?)", PM_ROLE);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", PM_ROLE);
        jdbc.update("delete from sys_role where role_key = ?", PM_ROLE);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values ('结算隔离测PM', ?, 997, 5, 0, false)", PM_ROLE);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', r.id, "
                + "'{\"base\":\"pm\",\"points\":[\"menu:settle\",\"page:settle\",\"act:settle.apply\","
                + "\"act:settle.bizApprove\",\"act:settle.reject\",\"act:project.tab.pm\",\"act:project.tab.biz\"]}'::jsonb "
                + "from sys_role r where r.role_key = ?", PM_ROLE);
        jdbc.update("delete from sys_user_role where user_id in (?, ?, ?)", pmId, otherId, dupId);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", pmId, PM_ROLE);
    }

    /** 挂供应商角色 + 主联系人权威链 (sid=S-9101), 返回会话 Cookie */
    private String supplierCookie() {
        Long userId = ensureUser(SUP_USER, SUP_NAME, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", userId);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'supplier'", userId);
        jdbc.update("delete from sup_contact where user_id = ?", userId);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101 and is_main = true", userId);
        return loginSession(SUP_USER, PW);
    }

    /** 直插一张例表申请 (createdBy 为 null = 历史行, 读侧回落 initiatorName) */
    private void apply(long id, String code, long projectId, int status, Long createdBy, String initiatorName) {
        insertApply(id, code, 9101, "隔离测供应商", projectId, "2026-10", status, 1, "镇江嘉创", 3, "100",
                createdBy, initiatorName);
    }

    private String get(String path, String session) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private String postAs(String session, String path, Object body) {
        HttpHeaders headers = cookieHeader(session);
        headers.add(HttpHeaders.CONTENT_TYPE, "application/json");
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    private int statusOf(String code) {
        Integer status = jdbc.queryForObject("select status from settle_apply where code = ?",
                Integer.class, code);
        return status == null ? -1 : status;
    }

    @SuppressWarnings("unchecked")
    private static List<String> codesOf(Object rows, String key) {
        return ((List<Map<String, Object>>) rows).stream().map(r -> (String) r.get(key)).toList();
    }
}
