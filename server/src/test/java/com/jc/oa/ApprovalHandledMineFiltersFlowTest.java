package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 刀4 列表筛选·切片2 (/handled /mine 加参打穿): formType/status 精确滤 (非法同未筛选,
 * /mine 既有行为不变) + kw 模糊三路 (单号词面/事由/发起人显示名 —— 三级兜底口径,
 * /mine 发起人恒为本人、/handled 落单据列)。行结构差异: /handled 分页主行 = 我动作过的
 * step (筛选谓词 join 单据), /mine 按 applicant; 排序行为照旧 (id 倒序 / actedAt 倒序)。
 */
class ApprovalHandledMineFiltersFlowTest extends PersonnelFlowTestSupport {

    private static final String MINE_PATH = "/api/approval/mine";
    private static final String HANDLED_PATH = "/api/approval/handled";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String APPROVER_USER = "hd_mine_appr";
    private static final String APPROVER_PASSWORD = "HdMineFilter123";
    private static final String BLANK_USER = "hd_mine_kw_blank";
    private static final String BLANK_PASSWORD = "TodoKwBlank123";
    private static final String REASON_PREFIX = "刀4列表筛选";

    private long approverId;
    private String approverCookie;
    private String blankCookie;

    @BeforeEach
    void establishFixtures() {
        cleanFixtureForms();
        ensureUser(APPROVER_USER, "已处理筛审批人", APPROVER_PASSWORD);
        approverId = idOf("select id from sys_user where username = '" + APPROVER_USER + "'");
        approverCookie = loginSession(APPROVER_USER, APPROVER_PASSWORD);
        // 密闭夹具 (照 ApprovalTodoFiltersFlowTest 同款): 公出/出差两型定义路由清空 → apply
        // 走自选链兜底, 不受同 fork 兄弟类留下的定义影响
        jdbc.update("delete from hros_approval_flow_def where form_type in (10, 11)");
        jdbc.update("delete from hros_approval_route where form_type in (10, 11)");
        // 空白昵称发起人: nickname 空串 + 档案绑定 → kw 发起人名列走三级兜底出档案名「张空白」
        Long blankId = ensureUser(BLANK_USER, "", BLANK_PASSWORD);
        grantAdminRole(BLANK_USER);
        long empId = onboard("FLOW-HDMINEKW", "张空白", 0, OaTime.today().minusDays(60));
        jdbc.update("update hros_employee set sys_user_id = ? where id = ?", blankId, empId);
        blankCookie = loginSession(BLANK_USER, BLANK_PASSWORD);
    }

    @AfterEach
    void cleanForms() {
        cleanFixtureForms();
    }

    /** 本类夹具单据物理清 (按事由前缀圈行, 先子后主, 不卷兄弟类/迁移种入行) */
    private void cleanFixtureForms() {
        String scope = "select id from hros_approval_form where reason like '" + REASON_PREFIX + "%'";
        jdbc.update("delete from hros_approval_step where form_id in (" + scope + ")");
        jdbc.update("delete from hros_approval_form where reason like '" + REASON_PREFIX + "%'");
    }

    @Test
    @DisplayName("/mine: formType/status 既有行为不变 (非法折未筛选); kw 命中事由/单号/本人显示名")
    void mineKeepsFormTypeStatusAndAddsKeyword() {
        applyAs(blankCookie, 10, REASON_PREFIX + "-张江园区巡检", 3, null);
        long trip = applyAs(blankCookie, 11, REASON_PREFIX + "-深圳客户支持", 5, 7);
        applyAs(blankCookie, 10, REASON_PREFIX + "-备件采购", 4, null);

        Set<String> all = mineIds("");
        assertThat(all).hasSize(3);

        // 既有 formType/status 行为不变
        assertThat(mineIds("?formType=11")).containsExactlyInAnyOrder(idOf(trip));
        assertThat(mineIds("?formType=10")).hasSize(2);
        assertThat(mineIds("?formType=abc")).isEqualTo(all);
        assertThat(mineIds("?status=1")).isEqualTo(all);
        assertThat(mineIds("?status=2")).isEmpty();

        // kw 事由 / 单号词面
        assertThat(mineIds("?kw=深圳")).containsExactlyInAnyOrder(idOf(trip));
        assertThat(mineIds("?kw=" + trip)).containsExactlyInAnyOrder(idOf(trip));
        // 发起人显示名三级兜底: 发起人恒为本人, 「张空白」命中 → 全集
        assertThat(mineIds("?kw=张空白")).isEqualTo(all);
        assertThat(mineIds("?kw=绝不命中的关键字")).isEmpty();
        // 组合: 类型 11 内事由「备件」无命中 → 交空
        assertThat(mineIds("?formType=11&kw=备件")).isEmpty();
    }

    @Test
    @DisplayName("/handled: formType/status 按单据列滤; kw 命中事由/单号/发起人显示名; 未动作节点不出行")
    void handledFiltersByFormColumnsAndKeyword() {
        long approved = applyAs(blankCookie, 11, REASON_PREFIX + "-深圳客户支持", 5, 7);
        long rejected = applyAs(blankCookie, 10, REASON_PREFIX + "-张江园区巡检", 3, null);
        long running = applyAs(blankCookie, 10, REASON_PREFIX + "-备件采购", 4, null);
        assertThat(code(postAs(approverCookie, "/api/approval/form/approve",
                Map.of("id", String.valueOf(approved))))).isEqualTo("OK");
        assertThat(code(postAs(approverCookie, "/api/approval/form/reject",
                Map.of("id", String.valueOf(rejected), "comment", "事由写清楚点")))).isEqualTo("OK");

        // 已处理 = 我动作过的节点各一行; 未动作的在途单不出行
        Set<String> all = handledIds("");
        assertThat(all).containsExactlyInAnyOrder(idOf(approved), idOf(rejected));

        assertThat(handledIds("?status=2")).containsExactlyInAnyOrder(idOf(approved));
        assertThat(handledIds("?status=1")).isEmpty();
        assertThat(handledIds("?formType=11")).containsExactlyInAnyOrder(idOf(approved));
        assertThat(handledIds("?formType=abc")).isEqualTo(all);

        assertThat(handledIds("?kw=深圳")).containsExactlyInAnyOrder(idOf(approved));
        assertThat(handledIds("?kw=" + approved)).containsExactlyInAnyOrder(idOf(approved));
        // 发起人显示名 (三级兜底「张空白」) 命中两单
        assertThat(handledIds("?kw=张空白")).isEqualTo(all);
        assertThat(handledIds("?kw=绝不命中的关键字")).isEmpty();
        // 组合谓词 AND (计划例子表: 状态 2 + 单号含某词面)
        assertThat(handledIds("?status=2&kw=" + approved)).containsExactlyInAnyOrder(idOf(approved));
        assertThat(handledIds("?status=2&formType=10")).isEmpty();
        // 在途单 (未动作) 不因 kw 命中事由混入
        assertThat(handledIds("?kw=备件")).isEmpty();
        assertThat(mineIds("?kw=备件")).containsExactlyInAnyOrder(idOf(running));
    }

    /** 发起单据 (自选链兜底, 链单节点 = 本类审批人), 回新单 id; endInDays null = 单日公出 */
    private long applyAs(String session, int formType, String reason, int startInDays,
            Integer endInDays) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("approverUserIds", List.of(String.valueOf(approverId)));
        body.put("reason", reason);
        body.put("startDate", OaTime.DATE.format(OaTime.today().plusDays(startInDays)));
        if (endInDays != null) {
            body.put("endDate", OaTime.DATE.format(OaTime.today().plusDays(endInDays)));
        }
        String resp = postAs(session, APPLY_PATH, body);
        assertThat(code(resp)).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /** /mine 行 id 集 (发起人 = 空白昵称用户视角), query 形如 "?formType=10" */
    private Set<String> mineIds(String query) {
        String body = getAs(blankCookie, MINE_PATH + query);
        assertThat(code(body)).isEqualTo("OK");
        return rows(body).stream()
                .map(r -> String.valueOf(r.get("id")))
                .collect(Collectors.toSet());
    }

    /** /handled 行 id 集 (审批人视角, 行 = step 携 form, 取 form.id), query 形如 "?status=2" */
    private Set<String> handledIds(String query) {
        String body = getAs(approverCookie, HANDLED_PATH + query);
        assertThat(code(body)).isEqualTo("OK");
        return rows(body).stream()
                .map(r -> ((Map<?, ?>) r.get("form")).get("id"))
                .map(String::valueOf)
                .collect(Collectors.toSet());
    }

    private static String idOf(long id) {
        return String.valueOf(id);
    }

    /** 指定会话 POST (业务失败也恒 200, 断言交给 envelope code) */
    private String postAs(String sessionCookie, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 指定会话 GET (读端点) */
    private String getAs(String sessionCookie, String path) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.GET,
                new HttpEntity<>(cookieHeader(sessionCookie)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
