package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ticket 05: 项目/客户主数据删除资金防线 (客户结算、项目专项费用) 与子表清理、客户待删锁结算周期.
 */
class MasterDataMoneyGuardTest extends CustomerTestSupport {

    private static final String BDIR_USER = "mdg_bdir";
    private static final String BDIR_PW = "MdGuard123";

    @BeforeEach
    void prepareDirector() {
        ensureSeed2130();
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
        Long uid = ensureUser(BDIR_USER, "主数据删除商务总监", BDIR_PW);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, id from sys_role where role_key = 'bdirector'
                on conflict (user_id, role_id) do nothing
                """, uid);
    }

    private void ensureSeed2130() {
        jdbc.update("""
                insert into hros_approval_custom_type
                  (form_type, name, remark, enabled, component, preset, ext, apply_hidden, retired)
                select 2130, '主数据删除申请', '客户/项目/供应商删除申请: 商务总监审批通过后执行逻辑删除',
                  true, null, false,
                  ('{"controls":["text","text#2","text#3","textarea"],'
                   || '"meta":{"text":{"name":"对象类型","required":true},'
                   || '"text#2":{"name":"对象主键","required":true},'
                   || '"text#3":{"name":"对象名称","required":true},'
                   || '"textarea":{"name":"删除原因","required":true}}}')::jsonb,
                  true, false
                 where not exists (select 1 from hros_approval_custom_type where form_type = 2130 and not deleted)
                """);
        jdbc.update("""
                insert into hros_approval_flow_def
                  (form_type, name, tree, dedup_mode, empty_node_mode, enabled)
                select 2130, '主数据删除申请默认审批',
                  '[{"kind":"approver","mode":"any","source":"role","roleKeys":["bdirector"]}]'::jsonb,
                  1, 1, true
                 where not exists (select 1 from hros_approval_flow_def where form_type = 2130 and def_kind = 1 and not deleted)
                """);
    }

    @Test
    void projectDeleteBlocksCustomerSettlementAndSpecialExpenseAndCleansCustomerPricing() {
        String custId = insertCustomer("MDG-PC", "主档防线项目客户");
        String code = "MDG-P1";
        long pid = insertTerminatedProject(code, "主档防线项目", Long.valueOf(custId));
        jdbc.update("""
                insert into settle_customer (project_id, period, amount_total, snapshot_customer_id, deleted)
                values (?, '2026-12', 100, ?, false)
                """, pid, Long.valueOf(custId));
        String settleBlocked = post("/api/project/delete-apply", Map.of("id", code, "reason", "项目清理"));
        assertThat(codeOf(settleBlocked)).isEqualTo("PRJ-0072");
        assertThat(message(settleBlocked)).contains("已录入客户结算");
        jdbc.update("update settle_customer set deleted = true where project_id = ?", pid);
        jdbc.update("""
                insert into fin_expense (code, kind, project_id, amount, deleted)
                values ('FYD-MDG-1', 'project', ?, 50, false)
                """, pid);
        String expenseBlocked = post("/api/project/delete-apply", Map.of("id", code, "reason", "项目清理"));
        assertThat(codeOf(expenseBlocked)).isEqualTo("PRJ-0072");
        assertThat(message(expenseBlocked)).contains("未删除项目专项费用");
        jdbc.update("update fin_expense set deleted = true where project_id = ?", pid);
        jdbc.update("insert into prj_customer_pricing (project_id, data_type, unit) values (?, '语音转写', '条')", pid);
        String applied = post("/api/project/delete-apply", Map.of("id", code, "reason", "项目清理"));
        assertThat(codeOf(applied)).isEqualTo("OK");
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        assertThat(codeOf(postAs(bdir, "/api/approval/form/approve",
                Map.of("id", JsonPath.read(applied, "$.data.formId"), "comment", "同意")))).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select deleted from prj_project where id = ?", Boolean.class, pid)).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from prj_customer_pricing where project_id = ? "
                + "and deleted = false", Integer.class, pid)).isZero();
    }

    @Test
    void customerDeleteBlocksSettlementLocksCycleAndCleansCycle() {
        String custId = insertCustomer("MDG-C1", "主档防线客户");
        assertThat(codeOf(post("/api/customer/status", Map.of("id", custId, "status", "停用")))).isEqualTo("OK");
        String projCode = "MDG-P2";
        long pid = insertTerminatedProject(projCode, "主档防线客户项目", Long.valueOf(custId));
        jdbc.update("""
                insert into settle_customer (project_id, period, amount_total, snapshot_customer_id, deleted)
                values (?, '2026-12', 100, ?, false)
                """, pid, Long.valueOf(custId));
        String blocked = post("/api/customer/delete-apply", Map.of("id", custId, "reason", "客户清理"));
        assertThat(codeOf(blocked)).isEqualTo("CUS-0016");
        assertThat(message(blocked)).contains("已录入客户结算");
        jdbc.update("update settle_customer set deleted = true where project_id = ?", pid);
        String cycleSaved = post("/api/settle/customer-cycle-save",
                Map.of("project", projCode, "type", "manual"));
        assertThat(codeOf(cycleSaved)).as(cycleSaved).isEqualTo("OK");
        String applied = post("/api/customer/delete-apply", Map.of("id", custId, "reason", "客户清理"));
        assertThat(codeOf(applied)).isEqualTo("OK");
        String formId = JsonPath.read(applied, "$.data.formId");
        String locked = post("/api/settle/customer-cycle-save",
                Map.of("project", projCode, "type", "monthly"));
        assertThat(codeOf(locked)).isEqualTo("STL-0070");
        String bdir = loginSession(BDIR_USER, BDIR_PW);
        assertThat(codeOf(postAs(bdir, "/api/approval/form/approve",
                Map.of("id", formId, "comment", "同意")))).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select deleted from cus_customer where id = ?", Boolean.class,
                Long.valueOf(custId))).isTrue();
        assertThat(jdbc.queryForObject("select count(*) from settle_project_cycle where project_id = ? "
                + "and deleted = false", Integer.class, pid)).isZero();
    }

    @Test
    void historicalInquiryQuoteDoesNotBlockCustomerDelete() {
        String custId = insertCustomer("MDG-C3", "询价历史客户");
        jdbc.update("""
                insert into inquiry_quote (customer_id, customer_name, biz_date)
                values (?, '询价历史客户', DATE '2026-12-01')
                """, Long.valueOf(custId));
        jdbc.update("""
                insert into pricing_history (side, entry_kind, counterparty_id, customer_id,
                    customer_name, source_doc_kind, source_doc_code, dedup_key)
                values ('customer', 'inquiry_quote', ?, ?, '询价历史客户', 'inquiry_quote',
                    'INQ-MDG-1', 'mdg-inq-history-1')
                """, Long.valueOf(custId), Long.valueOf(custId));
        assertThat(codeOf(post("/api/customer/status", Map.of("id", custId, "status", "停用"))))
                .isEqualTo("OK");
        String applied = post("/api/customer/delete-apply", Map.of("id", custId, "reason", "客户清理"));
        assertThat(codeOf(applied)).as(applied).isEqualTo("OK");
    }

    @Test
    void pendingProjectOrCustomerDeleteBlocksCustomerSettleSave() {
        String custId = insertCustomer("MDG-P3C", "待删锁客户");
        long pid = insertTerminatedProject("MDG-P3", "待删锁项目", Long.valueOf(custId));
        String projectApplied = post("/api/project/delete-apply", Map.of("id", "MDG-P3", "reason", "项目清理"));
        assertThat(codeOf(projectApplied)).isEqualTo("OK");
        Map<String, Object> saveBody = Map.of("project", "MDG-P3", "month", "2026-12",
                "startOn", "2026-12-01", "endOn", "2026-12-31", "mode", "gross", "grossTotal", "100");
        String projectBlocked = post("/api/settle/customer-save", saveBody);
        assertThat(codeOf(projectBlocked)).isEqualTo("STL-0072");
        assertThat(message(projectBlocked)).contains("项目");
        String custId2 = insertCustomer("MDG-C2", "待删锁客户二");
        assertThat(codeOf(post("/api/customer/status",
                Map.of("id", custId2, "status", "停用")))).isEqualTo("OK");
        insertTerminatedProject("MDG-P4", "待删锁项目二", Long.valueOf(custId2));
        String customerApplied = post("/api/customer/delete-apply",
                Map.of("id", custId2, "reason", "客户清理"));
        assertThat(codeOf(customerApplied)).isEqualTo("OK");
        String customerBlocked = post("/api/settle/customer-save", Map.of("project", "MDG-P4",
                "month", "2026-12", "startOn", "2026-12-01", "endOn", "2026-12-31",
                "mode", "gross", "grossTotal", "100"));
        assertThat(codeOf(customerBlocked)).isEqualTo("STL-0070");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id in (?, ?)",
                Integer.class, pid, jdbc.queryForObject("select id from prj_project where code = 'MDG-P4'",
                        Long.class))).isZero();
    }

    private long insertTerminatedProject(String code, String name, long customerId) {
        jdbc.update("""
                insert into prj_project (code, name, start_on, status, customer_id, pm, pms,
                                         biz_owner, biz_owners)
                values (?, ?, current_date, 6, ?, '管理员', '["管理员"]'::jsonb, '管理员',
                        '["管理员"]'::jsonb)
                """, code, name, customerId);
        return jdbc.queryForObject("select id from prj_project where code = ?", Long.class, code);
    }

    private static String codeOf(String json) {
        return JsonPath.read(json, "$.code");
    }

    private static String message(String json) {
        return JsonPath.read(json, "$.message");
    }

    private String postAs(String session, String path, Object body) {
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
