package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.handler.OaJsonb;
import java.math.BigDecimal;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 报销迁审批引擎端到端 (刀3 切片①): 自定义型 2100 (V238 种子) 引擎发起 → 引擎链审批 →
 * 回写 reim 镜像行。断言面 = 调用方看得见的库面后果 (reim 行折值/留痕/引擎 step 数),
 * /reim 七写端点不在本刀范围 (切片②转轨)。金额分支断言直接吃 V238 种子流程树。
 */
class ReimEngineMigrationFlowTest extends ReimEngineSeedSupport {

    private static final int FORM_TYPE = 2100;
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String UNDO_PATH = "/api/approval/form/undo";
    private static final String BRIDGE_EMP_NO = "FLOW-REIM-BASE";
    private static final String BASE_CODE = "BASE-REIM-T";

    @BeforeEach
    void ensureEngineSeed() {
        ensureReimProjectStub();
        ensureReimTemplateRow();
        ensureReimFlowDefRow();
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type = ?)", FORM_TYPE);
        jdbc.update("delete from hros_approval_form where form_type = ?", FORM_TYPE);
        // reim_log append-only 闸禁删 (无 FK), 留痕孤儿行照既有 reim 测试清理口径容忍
        jdbc.update("delete from reim_reimbursement where approval_form_id is not null");
        jdbc.update("delete from hros_employee where emp_no = ?", BRIDGE_EMP_NO);
        jdbc.update("delete from base_info where code = ?", BASE_CODE);
    }

    @Test
    @DisplayName("RE01 引擎发起报销 = 建镜像行 state 0 (单号/金额=明细合计/项目/费用类型折值)")
    void submitMirrorsReimRow() {
        long formId = applyReim("项目费用", "680", true);
        Map<String, Object> row = reimRowOf(formId);
        assertThat(String.valueOf(row.get("code"))).startsWith("BXM");
        assertThat(((Number) row.get("state")).intValue()).isZero();
        assertThat((BigDecimal) row.get("amount")).isEqualByComparingTo("680");
        assertThat(((Number) row.get("fee_type")).intValue()).isEqualTo(1);
        assertThat(((Number) row.get("project_id")).longValue()).isEqualTo(projectPid());
        assertThat(String.valueOf(row.get("project_name"))).isEqualTo(PROJECT_NAME);
        assertThat(String.valueOf(row.get("person_name"))).isEqualTo(SMOKE_NAME);
        assertThat(((Number) row.get("user_id")).longValue()).isEqualTo(selfId());
    }

    @Test
    @DisplayName("RE02 引擎整单通过 = 行 0→2 入付款池 + 审批通过留痕 (created_by 真落库, U09 读侧 acct 的源)")
    void approvePushesRowIntoPayPool() {
        long formId = applyReim("项目费用", "680", true);
        approveToEnd(formId);
        assertThat(((Number) reimRowOf(formId).get("state")).intValue()).isEqualTo(2);
        assertThat(logCount(formId, "APPROVAL")).isEqualTo(1);
        // U09 回归钉 (写端点退役后由引擎链承载): 留痕 created_by 由填充器从会话落, 恒 NULL = acct 全空
        Long logCreator = jdbc.queryForObject(
                "select created_by from reim_log where reim_id = ? and action = ?",
                Long.class, reimIdOf(formId), "APPROVAL");
        assertThat(logCreator).as("留痕 created_by 必落会话 id").isNotNull();
    }

    @Test
    @DisplayName("RE03 引擎驳回 = 行 0→4 + 驳回意见与留痕")
    void rejectPushesRowToRejected() {
        long formId = applyReim("项目费用", "120", true);
        rejectAtFirst(formId);
        Map<String, Object> row = reimRowOf(formId);
        assertThat(((Number) row.get("state")).intValue()).isEqualTo(4);
        assertThat(String.valueOf(row.get("reject_note"))).isEqualTo("测试驳回");
        assertThat(logCount(formId, "APPROVAL_REJECT")).isEqualTo(1);
    }

    @Test
    @DisplayName("RE04 金额分支: ≤500 单节点 / >500 两节点 (V238 流程树)")
    void amountBranchSteps() {
        long small = applyReim("非项目费用", "300", true);
        long large = applyReim("项目费用", "680", true);
        assertThat(approverSteps(small)).as("≤500 命中金额分支单节点").isEqualTo(1);
        assertThat(approverSteps(large)).as(">500 走默认两节点").isEqualTo(2);
    }

    @Test
    @DisplayName("RE05 发起人撤销 = 行并入已驳回终态 (reim 无撤销终态的登记取舍)")
    void undoMergesIntoRejected() {
        long formId = applyReim("项目费用", "88", true);
        // 撤销仅发起人 (APR-1040) —— 发起会话即夹具 smoke 会话
        assertOk(post(UNDO_PATH,
                Map.of("id", String.valueOf(formId), "reason", "填错了")));
        Map<String, Object> row = reimRowOf(formId);
        assertThat(((Number) row.get("state")).intValue()).isEqualTo(4);
        assertThat(String.valueOf(row.get("reject_note"))).isEqualTo("发起人撤销审批单");
    }

    @Test
    @DisplayName("RE06 2100报销与基地解耦 (ticket 10): 即使发起人所属部门挂接基地，新报销单 base_id 亦恒为 NULL")
    void baseDimensionDecoupledOnSubmit() {
        // 即使发起人部门绑定了基地，2100 报销不再自动推断回写基地归属
        empBridge(deptTech);
        attachTechBase();
        long linked = applyReim("项目费用", "120", true);
        assertThat(reimRowOf(linked).get("base_id")).isNull();

        jdbc.update("update hros_employee set department_id = ? where emp_no = ?",
                deptMkt, BRIDGE_EMP_NO);
        long unlinked = applyReim("非项目费用", "88", false);
        assertThat(reimRowOf(unlinked).get("base_id")).isNull();
    }

    @Test
    @DisplayName("RE07 报销已升内置预设 (V247): 行 preset=TRUE 且设计器删不掉 (背后挂回写, APR-1101)")
    void reimTypeIsUndeletablePreset() {
        Map<String, Object> row = jdbc.queryForMap("select preset, name, ext #>> '{meta,project,required}'"
                + " as proj_required from hros_approval_custom_type where form_type = ? and deleted = false", FORM_TYPE);
        assertThat(Boolean.parseBoolean(String.valueOf(row.get("preset"))))
                .as("报销行是预设行 → 设计器不可删除").isTrue();
        assertThat(String.valueOf(row.get("name"))).isEqualTo("报销");
        assertThat(String.valueOf(row.get("proj_required")))
                .as("关联项目放开必填 (V247 撤挂靠项目改留空)").isEqualTo("false");
        Long id = jdbc.queryForObject("select id from hros_approval_custom_type "
                + "where form_type = ? and deleted = false", Long.class, FORM_TYPE);
        String resp = post("/api/approval/customtype/delete", Map.of("id", String.valueOf(id)));
        assertThat(resp).contains("系统预设组件不可删除");
        // 删除被拒后行必须还在 (回写锚点不能被悄悄掐断)
        assertThat(jdbc.queryForObject("select count(*) from hros_approval_custom_type "
                + "where form_type = ? and deleted = false", Integer.class, FORM_TYPE)).isEqualTo(1);
    }

    @Test
    @DisplayName("RE08 关联项目放开必填 (V247 撤挂靠项目改留空): 不带项目发起放行, 行 project_id NULL")
    void projectControlOptional() {
        // 项目费用轨 (最严场景): 旧必填闸下此载荷必被 APR-1099 拒, 放开后没填就留空
        Map<String, Object> row = reimRowOf(applyReim("项目费用", "60", false));
        assertThat(((Number) row.get("fee_type")).intValue()).isEqualTo(1);
        assertThat(row.get("project_id")).isNull();
    }

    @Test
    @DisplayName("RE09 /api/reim/mark-paid 空 ids 拒判 REIM-0004 (原 ReimErrorCodeTest 并入)")
    void markPaidEmptyIdsRejected() {
        assertThat(code(post("/api/reim/mark-paid", Map.of("ids", List.of()))))
                .isEqualTo("REIM-0004");
    }

    // ──── 夹具 ────

    /** 引擎发起报销 (V252 基准形状: 整单「报销类型」走 expense_flow_type, 费用归属取明细行内
     *  「费用类型」列 expense_type); withProject=false = 留空轨 (V247 放开必填) */
    private long applyReim(String feeLabel, String linesAmount, boolean withProject) {
        Map<String, Object> formDict = Map.of("k", "dictPick", "v", "差旅费");
        Map<String, Object> ext = new HashMap<>();
        ext.put("ctrls", withProject ? List.of(formDict,
                Map.of("k", "project", "v", "{\"id\":\"" + PROJECT_CODE
                        + "\",\"name\":\"" + PROJECT_NAME + "\"}")) : List.of(formDict));
        Map<String, Object> row = new HashMap<>();
        row.put("dictPick", feeLabel);
        row.put("date", "2026-11-12");
        row.put("amount", linesAmount);
        row.put("textarea", "");
        row.put("attach", List.of(Map.of("name", "e2e-发票.pdf", "size", 16,
                "path", "approval/test/fake.pdf")));
        ext.put("lines", List.of(Map.of("k", "lines", "rows", List.of(row))));
        Map<String, Object> body = new HashMap<>();
        body.put("formType", FORM_TYPE);
        body.put("reason", "引擎报销迁移集成测试");
        body.put("startDate", "2026-11-12");
        body.put("attachments", List.of(Map.of("name", "e2e-发票.pdf", "size", 16, "type",
                "application/pdf", "path", "approval/test/fake.pdf")));
        body.put("ext", OaJsonb.write(ext));
        String resp = post(APPLY_PATH, body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /** 引擎镜像行 (按回写锚 approval_form_id 定位) */
    private Map<String, Object> reimRowOf(long formId) {
        return jdbc.queryForMap("select code, state, amount, fee_type, project_id, project_name, "
                + "person_name, user_id, base_id, reject_note from reim_reimbursement "
                + "where approval_form_id = ?", formId);
    }

    private int logCount(long formId, String action) {
        Integer n = jdbc.queryForObject("select count(*) from reim_log where reim_id = ? "
                + "and action = ?", Integer.class, reimIdOf(formId), action);
        return n == null ? 0 : n;
    }

    private long reimIdOf(long formId) {
        Long id = jdbc.queryForObject("select id from reim_reimbursement where approval_form_id = ?",
                Long.class, formId);
        assertThat(id).isNotNull();
        return id;
    }

    private int approverSteps(long formId) {
        Integer n = jdbc.queryForObject("select count(*) from hros_approval_step "
                + "where form_id = ? and node_kind = 1", Integer.class, formId);
        return n == null ? 0 : n;
    }

    private long projectPid() {
        Long pid = jdbc.queryForObject("select id from prj_project where code = ? and deleted = false",
                Long.class, PROJECT_CODE);
        assertThat(pid).isNotNull();
        return pid;
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    /** smoke 账号员工桥桩 (FLOW- 段; 未删 sys_user_id 1:1 唯一, 先清后插, 夹具照 BaseAffiliationTest 直插口径) */
    private void empBridge(long deptId) {
        jdbc.update("delete from hros_employee where sys_user_id = ?", selfId());
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, department_id, "
                + "work_status, sys_user_id) values (?, '报销基地冒烟', 1, ?, 2, ?)",
                BRIDGE_EMP_NO, deptId, selfId());
    }

    /** 基地挂接桩 (jdbc 直插 = 模拟挂接, 绕开写入口挂靠闸; BaseAffiliationTest.attachBase 同款) */
    private long attachTechBase() {
        jdbc.update("insert into base_info (dept_id, code, name, status) values (?, ?, ?, 1)",
                deptTech, BASE_CODE, "报销测试基地");
        return idOf("select id from base_info where code = '" + BASE_CODE + "'");
    }
}
