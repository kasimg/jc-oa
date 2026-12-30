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
 * 刀4 列表筛选·切片1 (/todo 加参打穿): formType/status 精确滤 (非法同未筛选) +
 * kw 模糊命中单号词面 (id) / 事由 reason / 发起人显示名 —— 显示名照刀1 displayName
 * 三级兜底口径 (nickname 空白折档案名再折用户名), 用空白昵称 + 档案绑定的发起人钉兜底分支。
 * 无参调用行为不变由既有链路保证 (谓词 null 全真)。/handled /mine 与前端归横向切片。
 */
class ApprovalTodoFiltersFlowTest extends PersonnelFlowTestSupport {

    private static final String TODO_PATH = "/api/approval/todo";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String APPROVER_USER = "todo_filter_appr";
    private static final String APPROVER_PASSWORD = "TodoFilter123";
    private static final String BLANK_USER = "todo_kw_blank";
    private static final String BLANK_PASSWORD = "TodoKwBlank123";
    private static final String REASON_PREFIX = "刀4列表筛选";

    private long approverId;
    private String approverCookie;
    private String blankCookie;

    @BeforeEach
    void establishFixtures() {
        cleanFixtureForms();
        ensureUser(APPROVER_USER, "待办筛审批人", APPROVER_PASSWORD);
        approverId = idOf("select id from sys_user where username = '" + APPROVER_USER + "'");
        approverCookie = loginSession(APPROVER_USER, APPROVER_PASSWORD);
        // 密闭夹具 (照 ApprovalFormFlowTest 同款): 公出/出差两型定义路由清空 → apply 走自选链兜底,
        // 不受同 fork 兄弟类留下的定义影响
        jdbc.update("delete from hros_approval_flow_def where form_type in (10, 11)");
        jdbc.update("delete from hros_approval_route where form_type in (10, 11)");
        // 空白昵称发起人: nickname 空串 + 档案绑定 → kw 的发起人名列走三级兜底出档案名
        Long blankId = ensureUser(BLANK_USER, "", BLANK_PASSWORD);
        grantAdminRole(BLANK_USER);
        long empId = onboard("FLOW-TODOKW", "张空白", 0, OaTime.today().minusDays(60));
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
    @DisplayName("formType 精确滤 + 非法折未筛选; status 滤与审批中谓词 AND (非 1 交空)")
    void formTypeAndStatusFilterTodoRows() {
        long outing = applyAs(cookie, 10, REASON_PREFIX + "-张江园区巡检", 3, null);
        long trip = applyAs(cookie, 11, REASON_PREFIX + "-深圳客户支持", 5, 7);
        long blankOuting = applyAs(blankCookie, 10, REASON_PREFIX + "-备件采购", 4, null);

        Set<String> all = todoIds("");
        assertThat(all).containsExactlyInAnyOrder(idOf(outing), idOf(trip), idOf(blankOuting));

        assertThat(todoIds("?formType=10")).containsExactlyInAnyOrder(idOf(outing), idOf(blankOuting));
        assertThat(todoIds("?formType=11")).containsExactlyInAnyOrder(idOf(trip));
        // 非法值同未筛选不报错 (org/personnel 口径)
        assertThat(todoIds("?formType=abc")).isEqualTo(all);
        assertThat(todoIds("?status=1")).isEqualTo(all);
        assertThat(todoIds("?status=2")).isEmpty();
    }

    @Test
    @DisplayName("kw 模糊: 单号词面/事由/发起人显示名 (三级兜底) 三列命中; 组合谓词 AND")
    void keywordMatchesCodeReasonAndApplicantName() {
        long outing = applyAs(cookie, 10, REASON_PREFIX + "-张江园区巡检", 3, null);
        long trip = applyAs(cookie, 11, REASON_PREFIX + "-深圳客户支持", 5, 7);
        long blankOuting = applyAs(blankCookie, 10, REASON_PREFIX + "-备件采购", 4, null);

        // 事由 (张江) + 发起人显示名三级兜底 (张空白: nickname 空 → 档案名) 两路命中
        assertThat(todoIds("?kw=张")).containsExactlyInAnyOrder(idOf(outing), idOf(blankOuting));
        assertThat(todoIds("?kw=张空白")).containsExactlyInAnyOrder(idOf(blankOuting));
        // 单号词面: id 子串命中
        assertThat(todoIds("?kw=" + outing)).containsExactlyInAnyOrder(idOf(outing));
        // 无命中
        assertThat(todoIds("?kw=绝不命中的关键字")).isEmpty();
        // 组合: 类型 11 内无「张」命中文本 → 交空
        assertThat(todoIds("?formType=11&kw=张")).isEmpty();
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

    /** /todo 行 id 集 (审批人视角), query 形如 "?formType=10" */
    private Set<String> todoIds(String query) {
        String body = getAs(approverCookie, TODO_PATH + query);
        assertThat(code(body)).isEqualTo("OK");
        return rows(body).stream()
                .map(r -> String.valueOf(r.get("id")))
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
