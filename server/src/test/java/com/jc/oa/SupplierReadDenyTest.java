package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.permission.PermissionPolicy;
import com.jc.oa.common.permission.ScopeRules;
import java.io.IOException;
import java.nio.file.Path;
import java.util.List;
import java.util.Map;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商权限读面收口 (docs/任务计划-门户流程节点收口-2026-12-22.md §3.3/§3.4 P1–P4):
 * 审批域全部读键 denyBases 加 supplier; urgeLogs 移出 supplier self 白名单 (整键不发 rows=null);
 * 主站 (管理员/商务) 读候选与催办留痕行为不变; policy 生成器 --check 与词表同源。
 */
@Tag("data-safety")
public class SupplierReadDenyTest extends SettleTestSupport {

    private static final String PW = "SupDeny123";
    private static final String SUP_USER = "sup_deny_u";
    private static final String BIZ_USER = "sup_deny_biz";
    /** 审批域读键全集 (生成器 DENY_BASES 加 supplier 的 12 键, 计划档 §3.3 权限行) */
    private static final List<String> APPROVAL_KEYS = List.of(
            "approvalCandidates", "approvalBaseCandidates", "approvalCoAccountCandidates",
            "approvalProjectCandidates", "approvalCustomType", "approvalDetail", "approvalFlowDef",
            "approvalHandled", "approvalMine", "approvalPatchCardUsage", "approvalRoutes", "approvalTodo");
    /** 审批候选四端点 (读键 → HTTP 路径) */
    private static final Map<String, String> CANDIDATE_PATHS = Map.of(
            "approvalCandidates", "/api/approval/candidates",
            "approvalBaseCandidates", "/api/approval/base/candidates",
            "approvalCoAccountCandidates", "/api/approval/coaccount/candidates",
            "approvalProjectCandidates", "/api/approval/project/candidates");

    private String supplierCookie;
    private String businessCookie;

    @BeforeEach
    void seedSessionsAndUrgeLog() {
        insertSup(9101, "拒读供应商", "拒读联系人", "4402****9101");
        Long supUid = ensureUser(SUP_USER, "拒读供应商账号", PW);
        jdbc.update("delete from sys_user_role where user_id = ?", supUid);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101 and is_main = true", supUid);
        jdbc.update("""
                insert into settle_urge_log (code, month, target, channels, note, operator_name, created_at)
                values ('UG-DENY-901', '2026-09', 'S-9101', '["站内消息"]', '催供应商', ?, now())
                """, SMOKE_NAME);
        supplierCookie = loginSession(SUP_USER, PW);
        Long bizUid = ensureUser(BIZ_USER, "拒读商务账号", PW);
        jdbc.update("delete from sys_user_role where user_id = ?", bizUid);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = 'business'", bizUid);
        businessCookie = loginSession(BIZ_USER, PW);
    }

    @Test
    @DisplayName("P1 ✗ 审批域 12 读键 denyBases 含 supplier (生成器词表/磁盘 policy 同源)")
    void approvalReadKeysDenySupplierPinned() {
        PermissionPolicy policy = new PermissionPolicy();
        for (String key : APPROVAL_KEYS) {
            assertThat(policy.readRule(key).denyBases()).as("读键 " + key + " denyBases")
                    .containsExactly("supplier");
        }
    }

    @Test
    @DisplayName("P1 ✗ 供应商 GET 审批候选四键: rows=null 整键不发 (无内部候选人)")
    void supplierApprovalCandidateEndpointsReturnNullRows() {
        for (Map.Entry<String, String> entry : CANDIDATE_PATHS.entrySet()) {
            assertThat(rowsOf(supplierCookie, entry.getValue()))
                    .as(entry.getKey() + " rows").isNull();
        }
    }

    @Test
    @DisplayName("P2 ✗ urgeLogs 移出 supplier self 白名单: SELF_PASS_KEYS 不含, selfNarrowed 返回 null")
    void urgeLogsRemovedFromSelfWhitelist() {
        assertThat(ScopeRules.SELF_PASS_KEYS).doesNotContain("urgeLogs");
        assertThat(ScopeRules.selfNarrowed("urgeLogs",
                List.of(Map.of("id", "U1", "pm", "S-9101")), "S-9101")).isNull();
    }

    @Test
    @DisplayName("P2 ✗ 供应商 GET /api/urgeLogs: rows=null 整键不发")
    void supplierUrgeLogsEndpointReturnsNullRows() {
        assertThat(rowsOf(supplierCookie, "/api/urgeLogs")).isNull();
    }

    @Test
    @DisplayName("P3 ✓ 主站回归: 管理员/商务读审批候选与 urgeLogs 完整返回, 行为不变")
    void adminAndBusinessStillReadCandidatesAndUrgeLogs() {
        for (String session : List.of(cookie, businessCookie)) {
            for (Map.Entry<String, String> entry : CANDIDATE_PATHS.entrySet()) {
                assertThat(rowsOf(session, entry.getValue()))
                        .as("候选 " + entry.getKey()).isInstanceOf(List.class);
            }
            assertThat((List<?>) rowsOf(session, "/api/approval/candidates")).as("approvalCandidates").isNotEmpty();
            Object urgeLogs = rowsOf(session, "/api/urgeLogs");
            assertThat(urgeLogs).as("urgeLogs").isInstanceOf(List.class);
            if (session.equals(cookie)) {
                assertThat((List<?>) urgeLogs).as("admin urgeLogs").isNotEmpty();
            }
        }
    }

    @Test
    @DisplayName("P4 ✓ policy 新鲜度: 生成器 --check 退出 0 (金矩阵/Scope 矩阵同批重钉)")
    void policyGeneratorCheckPasses() throws IOException, InterruptedException {
        Path java = Path.of(System.getProperty("java.home"), "bin", "java");
        Process process = new ProcessBuilder(java.toString(), "tools/GenPermissionPolicy.java", "--check")
                .redirectErrorStream(true)
                .start();
        String output = new String(process.getInputStream().readAllBytes());
        assertThat(process.waitFor(5, TimeUnit.MINUTES)).as("生成器超时").isTrue();
        assertThat(process.exitValue()).as("--check 输出:\n" + output).isZero();
    }

    /** GET /api/<path> 的 $.data.rows 原形 (整键不发 = null); 信封恒 OK */
    private Object rowsOf(String session, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        String body = resp.getBody();
        assertThat(code(body)).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data['rows']", Object.class);
    }
}
