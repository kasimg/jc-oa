package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.approval.writeback.ApprovalWritebackNotifier;
import java.math.BigDecimal;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

import static org.assertj.core.api.Assertions.assertThat;

/** Ticket 10 基地支出集成测试共用夹具 */
abstract class BaseOperatingExpenseTestSupport extends BaseTestSupport {

    static final int FORM_TYPE = 2140;
    static final String CAT_LIST = "/api/base-operating/expense/categories";
    static final String CAT_SAVE = "/api/base-operating/expense/category/save";
    static final String CAT_TOGGLE = "/api/base-operating/expense/category/toggle";
    static final String CAT_DELETE = "/api/base-operating/expense/category/delete";
    static final String EXP_LIST = "/api/base-operating/expense/list";
    static final String EXP_DETAIL = "/api/base-operating/expense/detail";
    static final String FILING_CREATE = "/api/base-operating/expense/filing/create";
    static final String FILING_UPDATE = "/api/base-operating/expense/filing/update";
    static final String FILING_VOID = "/api/base-operating/expense/filing/void";

    static final String APPLY_PATH = "/api/approval/form/apply";
    static final String APPROVE_PATH = "/api/approval/form/approve";
    static final String REJECT_PATH = "/api/approval/form/reject";
    static final String UNDO_PATH = "/api/approval/form/undo";

    static final long DEPT_HQ = 919200L;
    static final long DEPT_A = 919201L;
    static final long DEPT_B = 919202L;
    static final long DEPT_C = 919203L;

    @Autowired
    protected JdbcTemplate expJdbc;
    @Autowired
    protected ApprovalWritebackNotifier writebackNotifier;

    protected long enabledBaseA;
    protected long enabledBaseB;
    protected long disabledBaseC;
    protected long approver1Id;
    protected long approver2Id;

    protected String opACookie;
    protected String viewACookie;
    protected String approver1Cookie;
    protected String approver2Cookie;

    @BeforeEach
    void setupExpenseFixtures() {
        resetExpenseData();
        seedDeptsAndBases();
        seedUsersAndCookies();
    }

    @AfterEach
    void cleanupExpenseFixtures() {
        cleanTables("base_expense_log", "base_operating_expense");
        expJdbc.update("delete from base_expense_category where preset = false");
        expJdbc.update("update base_expense_category set enabled = true, deleted = false");
        expJdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type = ?)", FORM_TYPE);
        expJdbc.update("delete from hros_approval_form where form_type = ?", FORM_TYPE);
        expJdbc.update("delete from hros_approval_flow_def where form_type = ?", FORM_TYPE);
        expJdbc.update("delete from hros_employee where emp_no like 'SEED-BOE-%'");
        expJdbc.update("delete from hros_department where id between 919200 and 919209");
    }

    private void resetExpenseData() {
        cleanTables("base_expense_log", "base_operating_expense");
        expJdbc.update("delete from base_expense_category where preset = false");
        expJdbc.update("update base_expense_category set enabled = true, deleted = false");
        expJdbc.update("delete from sys_dict_data where dict_type = 'base_expense_category'");
        expJdbc.update("""
                insert into sys_dict_data (dict_type, dict_label, dict_value, dict_sort, status)
                select 'base_expense_category', name, name, sort_num, 0
                  from base_expense_category where deleted = false and enabled = true
                 order by sort_num, id
                """);
        expJdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type = ?)", FORM_TYPE);
        expJdbc.update("delete from hros_approval_form where form_type = ?", FORM_TYPE);
        expJdbc.update("delete from hros_approval_flow_def where form_type = ?", FORM_TYPE);
        ensureForm2140Seed();
        expJdbc.update("delete from hros_employee where emp_no like 'SEED-BOE-%'");
        expJdbc.update("delete from hros_department where id between 919200 and 919209");
    }

    private void seedDeptsAndBases() {
        insertDept(DEPT_HQ, "集团总部", 2, null);
        insertDept(DEPT_A, "基地甲分公司", 7, DEPT_HQ);
        insertDept(DEPT_B, "基地乙分公司", 7, DEPT_HQ);
        insertDept(DEPT_C, "未启用基地分公司", 7, DEPT_HQ);
        enabledBaseA = insertBase("BASE-BOE-A", "基地甲", DEPT_A, true);
        enabledBaseB = insertBase("BASE-BOE-B", "基地乙", DEPT_B, true);
        disabledBaseC = insertBase("BASE-BOE-C", "未启用基地丙", DEPT_C, false);
    }

    private void seedUsersAndCookies() {
        insertEmployee("boe_op_a", "SEED-BOE-1", "甲基地经办人", DEPT_A);
        grantPoints("boe_op_a", "boe_role_expense", "menu:base-operating",
                "act:baseoperating.view", "act:baseoperating.expense");
        opACookie = loginSession("boe_op_a", PASSWORD);

        insertEmployee("boe_view_a", "SEED-BOE-2", "甲基地查看员", DEPT_A);
        grantPoints("boe_view_a", "boe_role_view", "menu:base-operating", "act:baseoperating.view");
        viewACookie = loginSession("boe_view_a", PASSWORD);

        insertEmployee("boe_apr1", "SEED-BOE-3", "支出审批人一", DEPT_HQ);
        approver1Id = userIdOf("boe_apr1");
        approver1Cookie = loginSession("boe_apr1", PASSWORD);

        insertEmployee("boe_apr2", "SEED-BOE-4", "支出审批人二", DEPT_HQ);
        approver2Id = userIdOf("boe_apr2");
        approver2Cookie = loginSession("boe_apr2", PASSWORD);
    }

    protected String submitExpenseApproval(String cookie, long targetBaseId, String category,
            String amount, String occurredOn, String attributionMonth, String reason,
            String payerEntity, String payeeName, String payeeBank, String payeeAccount,
            String expectedPayDate) {
        List<Map<String, Object>> ctrls = new java.util.ArrayList<>();
        ctrls.add(Map.of("k", "base", "v", "{\"id\":\"" + targetBaseId + "\",\"name\":\"基地\"}"));
        ctrls.add(Map.of("k", "dictPick", "v", category));
        ctrls.add(Map.of("k", "date", "v", occurredOn));
        if (attributionMonth != null && !attributionMonth.isBlank()) {
            ctrls.add(Map.of("k", "text", "v", attributionMonth));
        }
        ctrls.add(Map.of("k", "textarea", "v", reason));
        ctrls.add(Map.of("k", "text#2", "v", payerEntity));
        ctrls.add(Map.of("k", "text#3", "v", payeeName));
        ctrls.add(Map.of("k", "text#4", "v", payeeBank));
        ctrls.add(Map.of("k", "text#5", "v", payeeAccount));
        if (expectedPayDate != null && !expectedPayDate.isBlank()) {
            ctrls.add(Map.of("k", "date#2", "v", expectedPayDate));
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("formType", FORM_TYPE);
        body.put("amount", new BigDecimal(amount));
        body.put("ext", OaJsonb.write(Map.of("ctrls", ctrls)));
        body.put("attachments", List.of(Map.of("name", "申请凭证.pdf", "size", 64,
                "type", "application/pdf", "path", "approval/baseop/doc.pdf")));
        return postAs(cookie, APPLY_PATH, body);
    }

    protected void configureAmountBranchFlowDef() {
        String tree = OaJsonb.write(List.of(Map.of(
                "kind", "branch",
                "branches", List.of(Map.of(
                        "name", "大额>1000两级审批", "priority", 1,
                        "conditions", List.of(Map.of("dim", "amount", "op", 1, "values", List.of(), "value", 1000)),
                        "nodes", List.of(Map.of(
                                "kind", "approver", "mode", "sequence", "source", "members",
                                "userIds", List.of(String.valueOf(approver1Id), String.valueOf(approver2Id)))))),
                "defaultNodes", List.of(Map.of(
                        "kind", "approver", "mode", "sequence", "source", "members",
                        "userIds", List.of(String.valueOf(approver1Id)))))));
        expJdbc.update("update hros_approval_flow_def set tree = ?::jsonb where form_type = ? and deleted = false",
                tree, FORM_TYPE);
    }

    private void ensureForm2140Seed() {
        expJdbc.update("""
                INSERT INTO hros_approval_custom_type
                  (form_type, name, remark, enabled, component, preset, ext, apply_hidden, retired)
                SELECT 2140, '基地支出申请表', '需财务付款的基地支出统一申请表', TRUE, NULL, TRUE,
                  '{"controls":["base","dictPick","amount","date","text","textarea","text#2","text#3","text#4","text#5","date#2","attach"],
                    "meta":{
                      "base":{"name":"所属基地","required":true},
                      "dictPick":{"name":"支出分类","required":true,"dictType":"base_expense_category"},
                      "amount":{"name":"费用金额","required":true},"date":{"name":"发生日期","required":true},
                      "text":{"name":"费用归属月","required":false},"textarea":{"name":"事由","required":true},
                      "text#2":{"name":"付款主体","required":true},"text#3":{"name":"收款方","required":true},
                      "text#4":{"name":"收款银行","required":true},"text#5":{"name":"收款账号","required":true},
                      "date#2":{"name":"期望付款日","required":false},"attach":{"name":"附件","required":false}}}'::jsonb,
                  FALSE, FALSE
                WHERE NOT EXISTS (SELECT 1 FROM hros_approval_custom_type WHERE form_type = 2140 AND deleted = FALSE)
                """);
        expJdbc.update("""
                INSERT INTO hros_approval_flow_def (form_type, name, tree, dedup_mode, empty_node_mode, enabled)
                SELECT 2140, '基地支出默认审批',
                  '[{"kind":"approver","mode":"sequence","source":"applicant_choice","userIds":[]}]'::jsonb, 1, 1, TRUE
                WHERE NOT EXISTS (SELECT 1 FROM hros_approval_flow_def WHERE form_type = 2140 AND deleted = FALSE)
                """);
    }

    protected long firstCategoryId() {
        return expJdbc.queryForObject(
                "select id from base_expense_category where deleted = false and enabled = true order by sort_num, id limit 1",
                Long.class);
    }

    private void insertDept(long id, String name, int category, Long parentId) {
        expJdbc.update("""
                insert into hros_department (id, name, category, status, parent_id)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 2, ?)
                """, id, name, category, parentId);
    }

    private long insertBase(String code, String name, long deptId, boolean operatingEnabled) {
        expJdbc.update("""
                insert into base_info (dept_id, code, name, status, operating_enabled)
                values (?, ?, ?, 1, ?)
                """, deptId, code, name, operatingEnabled);
        return expJdbc.queryForObject("select id from base_info where code = ?", Long.class, code);
    }

    protected void insertEmployee(String username, String empNo, String empName, long deptId) {
        ensureEmployee(username, empName, deptId);
        long sysUserId = userIdOf(username);
        expJdbc.update("delete from hros_employee where emp_no = ?", "SEED-BT-" + username);
        expJdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, work_status, hire_date, sys_user_id)
                values (?, ?, 1, ?, 2, current_date - 30, ?)
                """, empNo, empName, deptId, sysUserId);
    }

    protected static long extractId(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.parse(json).read("$.data.id", Object.class)));
    }

    protected static long extractFormId(String json) {
        assertThat(code(json)).isEqualTo("OK");
        return Long.parseLong(String.valueOf(JsonPath.parse(json).read("$.data.form.id", Object.class)));
    }

    protected long userIdOf(String username) {
        return expJdbc.queryForObject("select id from sys_user where username = ? and deleted = false",
                Long.class, username);
    }
}
