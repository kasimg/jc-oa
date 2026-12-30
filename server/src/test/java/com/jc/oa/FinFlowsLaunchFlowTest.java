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
 * 财务五条流程端到端 (刀4 纯 seed 刀): V239 种子的五条自定义型 2110~2114 引擎发起 →
 * 链物化 → 审到终局。断言面 = step 表 node_kind=1 行数与 sign_mode 分布 (树形状即种子,
 * 分支命中直接吃 V239 树) + 终局 status=2 (五条纯备案零回写, 批完即终局)。
 * 特批分支 = smoke 账号 jdbc 绑演示标签后发起 (empTag 维判定经 hros_employee 桥)。
 */
class FinFlowsLaunchFlowTest extends PersonnelApprovalTestSupport {

    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String ATTACH_NAME = "e2e-凭证.pdf";

    private long coAccountId;
    private long employeeId;

    @BeforeEach
    void seedStubs() throws Exception {
        // V239 种入行 (模板/流程树/标签) 幂等补缺 (2026-11-12 跨类污染同债, 见 reseed 脚本头)
        reseedFrom("db/reseed/fin-flows.sql");
        // 申请人员工桩 (empTag 桥 hros_employee.sys_user_id; FLOW- 段随 purgeFlowFixtures 清)
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id,
                    position_id, hire_date, probation_months, work_status)
                values ('FLOW-FIN-EMP', '财务流程冒烟员工', 1, ?, ?, ?, '2026-01-01', 0, 2)
                """, selfId(), deptTech, posDev);
        employeeId = idOf("select id from hros_employee where emp_no = 'FLOW-FIN-EMP'");
        // 公司账户桩 (发票开具购方主体控件按 id 查库; 测试库只跑 Flyway 无业务 seed)
        jdbc.update("""
                insert into co_account (payer, bank, acct_no, kind)
                select '测试主体', '测试银行', 'TEST-FIN-ACCT-001', 1
                where not exists (select 1 from co_account where acct_no = 'TEST-FIN-ACCT-001')
                """);
        coAccountId = idOf("select id from co_account where acct_no = 'TEST-FIN-ACCT-001'");
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type between 2110 and 2114)");
        jdbc.update("delete from hros_approval_form where form_type between 2110 and 2114");
        // 只摘测试绑的 smoke 标签, V239 种子标签与 seed_apr02 绑定不动 (幂等种子只补缺)
        jdbc.update("delete from hros_emp_label_rel where employee_id = ?", employeeId);
        jdbc.update("delete from hros_employee where emp_no = 'FLOW-FIN-EMP'");
    }

    @Test
    @DisplayName("FF01 费用 300 未挂标签 = 默认列序签 3 步 + 抄送 3 行, 批完终局")
    void feeDefaultBranchSequence() {
        long formId = applyFin(2110, List.of(
                Map.of("k", "dictPick", "v", "差旅费"),
                Map.of("k", "date", "v", "2026-11-12")), "300", null, null);
        assertThat(approverSteps(formId)).as("默认列序签 3 步").isEqualTo(3);
        assertThat(signModes(formId)).as("依次签全 1").containsExactly(1, 1, 1);
        assertThat(ccSteps(formId)).as("抄送 3 行").isEqualTo(3);
        approveToEnd(formId);
        assertThat(formStatus(formId)).as("纯备案批完即终局").isEqualTo(2);
    }

    @Test
    @DisplayName("FF02 费用挂财务特批组 300 = 命中特批分支会签 3 步 (mode=3 全批推进)")
    void feeTagBranchCounterSign() {
        bindLabel("财务特批组");
        long formId = applyFin(2110, List.of(
                Map.of("k", "dictPick", "v", "招待费"),
                Map.of("k", "date", "v", "2026-11-12")), "300", null, null);
        assertThat(approverSteps(formId)).as("特批会签 3 步").isEqualTo(3);
        assertThat(signModes(formId)).as("会签全 3").containsExactly(3, 3, 3);
        approveAllPending(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("FF03 借款自选审批 (多选依次) = 自选 seed_apr01 一人物化 1 步 + 自选抄送留痕")
    void loanApplicantChoiceSequence() {
        long formId = applyFin(2111, List.of(
                Map.of("k", "date", "v", "2026-11-12"),
                Map.of("k", "date#2", "v", "2026-12-12"),
                Map.of("k", "dictPick", "v", "银行汇款"),
                Map.of("k", "text", "v", "张三"),
                Map.of("k", "text#2", "v", "13800000000")), "2000",
                List.of(seedApproverId()), List.of(userIdOf("seed_apr03")));
        assertThat(approverSteps(formId)).as("自选依次 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("自选抄送链尾留痕 1 行").isEqualTo(1);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("FF04 付款挂付款特批组 300 = 特批分支优先命中会签 (截图错位如实落)")
    void payTagBranchFirstPriority() {
        bindLabel("付款特批组");
        long formId = applyFin(2112, List.of(
                Map.of("k", "dictPick", "v", "电汇"),
                Map.of("k", "date", "v", "2026-11-12"),
                Map.of("k", "text", "v", "嘉创科技"),
                Map.of("k", "text#2", "v", "6222020000000000000"),
                Map.of("k", "text#3", "v", "工商银行")), "300", null, null);
        assertThat(approverSteps(formId)).as("特批分支优先命中会签 3 步").isEqualTo(3);
        assertThat(signModes(formId)).as("会签全 3").containsExactly(3, 3, 3);
        approveAllPending(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("FF05 发票开具 = 指定审批 1 步 + 指定抄送 2 行 + 自选抄送链尾 1 行")
    void invoiceDesignatedPlusChoiceCc() {
        long formId = applyFin(2113, List.of(
                Map.of("k", "coAccount", "v", "{\"id\":\"" + coAccountId
                        + "\",\"name\":\"测试主体\"}"),
                Map.of("k", "dictPick", "v", "企业单位"),
                Map.of("k", "text", "v", "嘉创网络科技有限公司"),
                Map.of("k", "text#2", "v", "91321100MA1XXXXX00")), "1000",
                List.of(userIdOf("seed_apr03")), List.of(userIdOf("seed_apr03")));
        assertThat(approverSteps(formId)).as("指定 seed_apr01 审批 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("指定 2 行 + 自选链尾 1 行").isEqualTo(3);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("FF06 采购自选或签 = 自选两人同 seq 或签 2 行, 一人批即终局")
    void purchaseApplicantChoiceAnySign() {
        long formId = applyFin(2114, List.of(
                Map.of("k", "text", "v", "人体工学椅 A 型"),
                Map.of("k", "date", "v", "2026-11-20"),
                Map.of("k", "number", "v", "10")), "8000",
                List.of(seedApproverId(), userIdOf("seed_apr02")),
                List.of(userIdOf("seed_apr03")));
        assertThat(approverSteps(formId)).as("或签 2 行").isEqualTo(2);
        assertThat(signModes(formId)).as("或签全 2").containsExactly(2, 2);
        approveAllPending(formId);
        assertThat(formStatus(formId)).as("或签一人批即终局").isEqualTo(2);
    }

    // ──── 夹具 ────

    /**
     * 引擎发起财务单 (ctrls 值件快照 + amount 走列 + 附件一件; 自选树必须带
     * approverUserIds, 自选抄送走请求 ccUserIds = appendSelfCc 链尾留痕)
     */
    private long applyFin(int formType, List<Map<String, Object>> ctrls, String amount,
            List<Long> approverUserIds, List<Long> ccUserIds) {
        Map<String, Object> ext = new HashMap<>();
        ext.put("ctrls", ctrls);
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("reason", "财务流程集成测试");
        body.put("startDate", "2026-11-12");
        if (approverUserIds != null) {
            body.put("approverUserIds", approverUserIds.stream().map(String::valueOf).toList());
        }
        if (ccUserIds != null) {
            body.put("ccUserIds", ccUserIds.stream().map(String::valueOf).toList());
        }
        if (amount != null) {
            body.put("amount", new BigDecimal(amount));
        }
        body.put("attachments", List.of(Map.of("name", ATTACH_NAME, "size", 16, "type",
                "application/pdf", "path", "approval/test/fake.pdf")));
        body.put("ext", OaJsonb.write(ext));
        String resp = post(APPLY_PATH, body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /**
     * 按未处理审批行逐个审到终局 (会签/或签多人节点指针双写恒 null,
     * approveToEnd 的单行指针口径不适用): 每轮批最小 seq 未处理行首行,
     * 与 current_seq 推进顺序天然一致, 链走完断言终局。
     */
    private void approveAllPending(long formId) {
        for (int i = 0; i < 12; i++) {
            List<Long> pending = jdbc.queryForList(
                    "select approver_user_id from hros_approval_step "
                            + "where form_id = ? and node_kind = 1 and action is null "
                            + "order by seq asc, id asc", Long.class, formId);
            if (pending.isEmpty()) {
                break;
            }
            assertOk(approve(officerSession(pending.get(0)), formId));
        }
        assertThat(formStatus(formId)).as("链走完应终局已通过").isEqualTo(2);
    }

    /** 给申请人 (smoke 员工桩) 绑 V239 演示标签 (empTag 维判定源) */
    private void bindLabel(String labelName) {
        jdbc.update("insert into hros_emp_label_rel (label_id, employee_id) "
                        + "select l.id, ? from hros_employee_label l "
                        + "where l.label_name = ? and l.deleted = false",
                employeeId, labelName);
    }

    private int approverSteps(long formId) {
        return stepCount(formId, 1);
    }

    private int ccSteps(long formId) {
        return stepCount(formId, 2);
    }

    private int stepCount(long formId, int nodeKind) {
        Integer n = jdbc.queryForObject("select count(*) from hros_approval_step "
                + "where form_id = ? and node_kind = ?", Integer.class, formId, nodeKind);
        return n == null ? 0 : n;
    }

    /** 审批行 sign_mode 列表 (seq 序; 1 依次 / 2 或签 / 3 会签) */
    private List<Integer> signModes(long formId) {
        return jdbc.queryForList("select sign_mode from hros_approval_step "
                + "where form_id = ? and node_kind = 1 order by seq asc, id asc",
                Integer.class, formId);
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    private long userIdOf(String username) {
        return idOf("select id from sys_user where username = '" + username + "'");
    }
}
