package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.common.base.handler.OaJsonb;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 行政+人事七条流程端到端 (刀5 纯 seed 刀): V240 种子的七条自定义型 2120~2126 引擎
 * 发起 → 链物化 → 审到终局。断言面 = step 表 node_kind=1 行数与 sign_mode 分布
 * (树形状即种子) + 终局 status=2 (七条纯备案零回写, 批完即终局)。
 * member/dept 值 = 单个 id 字符串 (ApprovalCtrlBindingGate.exists 单值闸实证);
 * 人事部绩效 2121 树内 initiator 条件限 seed 技术部 (V265 转换); 审批发起单源化刀后该条件
 * 只做路由 (发起全员, APR-1094 退役) —— smoke 员工桩挂技术部 = 命中分支链。
 */
class AdminHrFlowsLaunchFlowTest extends PersonnelApprovalTestSupport {

    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String ATTACH_NAME = "e2e-凭证.pdf";

    private long employeeId;

    @BeforeEach
    void seedStubs() throws Exception {
        // V240 种入的 2120~2126 模板与流程定义幂等补缺 (2026-11-12 跨类数据污染同债:
        // 审批自定义型测试类 @BeforeEach 清 form_type>=2000 两表, 同 fork 先清后跑即 APR-1002)
        reseedFrom("db/reseed/admin-hr-flows.sql");
        // 申请人员工桩 (2121 initiator 部门条件经 hros_employee.department_id 判; FLOW- 段随
        // purgeFlowFixtures 清)
        jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id,
                    position_id, hire_date, probation_months, work_status)
                values ('FLOW-ADHR-EMP', '行政人事流程冒烟员工', 1, ?, ?, ?, '2026-01-01', 0, 2)
                """, selfId(), deptTech, posDev);
        employeeId = idOf("select id from hros_employee where emp_no = 'FLOW-ADHR-EMP'");
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type between 2120 and 2126)");
        jdbc.update("delete from hros_approval_form where form_type between 2120 and 2126");
        jdbc.update("delete from hros_employee where emp_no = 'FLOW-ADHR-EMP'");
    }

    @Test
    @DisplayName("AH01 招聘需求 = 指定序签 1 步 + 抄送 2 行, dept/member 单 id 值过闸")
    void recruitDesignatedSequence() {
        long formId = applyAdmin(2120, List.of(
                Map.of("k", "dept", "v", String.valueOf(deptTech)),
                Map.of("k", "member", "v", String.valueOf(userIdOf("seed_apr02"))),
                Map.of("k", "text", "v", "CRM 客户端"),
                Map.of("k", "text#2", "v", "Java 工程师"),
                Map.of("k", "number", "v", "2"),
                Map.of("k", "date", "v", "2026-12-01"),
                Map.of("k", "dictPick", "v", "常规招聘"),
                Map.of("k", "textarea", "v", "项目扩编提需")), null, null);
        assertThat(approverSteps(formId)).as("指定 seed_apr01 序签 1 步").isEqualTo(1);
        assertThat(signModes(formId)).as("依次签").containsExactly(1);
        assertThat(ccSteps(formId)).as("抄送 seed_apr01/02 2 行").isEqualTo(2);
        approveToEnd(formId);
        assertThat(formStatus(formId)).as("纯备案批完即终局").isEqualTo(2);
    }

    @Test
    @DisplayName("AH02 人事部绩效 = initiator 部门条件命中 (smoke 桩挂技术部) 走分支链 序签 1 步 + 抄送 2 行")
    void hrPerfDeptScopeSequence() {
        long formId = applyAdmin(2121, List.of(
                Map.of("k", "textarea", "v", "12"),
                Map.of("k", "textarea#2", "v", "8"),
                Map.of("k", "textarea#3", "v", "到岗 8 人均一周内转正")), null, null);
        assertThat(approverSteps(formId)).as("指定 seed_apr01 序签 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("抄送 2 行").isEqualTo(2);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("AH03 用章 = 三人序签 3 步 (依次签) + 抄送 3 行, 批完终局")
    void sealThreeSequence() {
        long formId = applyAdmin(2122, List.of(
                Map.of("k", "dictPick", "v", "公章"),
                Map.of("k", "text", "v", "购销合同"),
                Map.of("k", "number", "v", "2"),
                Map.of("k", "date", "v", "2026-11-20")), null, null);
        assertThat(approverSteps(formId)).as("三人序签 3 步").isEqualTo(3);
        assertThat(signModes(formId)).as("依次签全 1").containsExactly(1, 1, 1);
        assertThat(ccSteps(formId)).as("抄送 3 行").isEqualTo(3);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("AH04 用车 = 三人会签 3 行 (mode=3 全批推进) + 抄送 2 行, 日期对+时长文本表达")
    void vehicleCounterSign() {
        long formId = applyAdmin(2123, List.of(
                Map.of("k", "date", "v", "2026-11-15"),
                Map.of("k", "date#2", "v", "2026-11-16"),
                Map.of("k", "text", "v", "2 天"),
                Map.of("k", "text#2", "v", "客户现场"),
                Map.of("k", "dictPick", "v", "车型1")), null, null);
        assertThat(approverSteps(formId)).as("会签 3 行").isEqualTo(3);
        assertThat(signModes(formId)).as("会签全 3").containsExactly(3, 3, 3);
        assertThat(ccSteps(formId)).as("抄送 2 行").isEqualTo(2);
        approveAllPending(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("AH05 图书借还 = 三人或签 3 行 (mode=2 一人批即终局) + 抄送 3 行")
    void bookAnySign() {
        long formId = applyAdmin(2124, List.of(
                Map.of("k", "text", "v", "重构：改善既有代码的设计"),
                Map.of("k", "date", "v", "2026-11-12"),
                Map.of("k", "date#2", "v", "2026-11-30")), null, null);
        assertThat(approverSteps(formId)).as("或签 3 行").isEqualTo(3);
        assertThat(signModes(formId)).as("或签全 2").containsExactly(2, 2, 2);
        assertThat(ccSteps(formId)).as("抄送 3 行").isEqualTo(3);
        approveAllPending(formId);
        assertThat(formStatus(formId)).as("或签一人批即终局").isEqualTo(2);
    }

    @Test
    @DisplayName("AH06 合同审批 = 申请人自选依次 1 步, 自选抄送走请求级通道链尾留痕 1 行")
    void contractApplicantChoiceSequence() {
        long formId = applyAdmin(2125, List.of(
                Map.of("k", "text", "v", "软件开发合同"),
                Map.of("k", "text#2", "v", "HT-2026-001"),
                Map.of("k", "date", "v", "2026-11-12"),
                Map.of("k", "text#3", "v", "嘉创科技"),
                Map.of("k", "text#4", "v", "张三"),
                Map.of("k", "text#5", "v", "甲方科技有限公司"),
                Map.of("k", "text#6", "v", "李四")),
                List.of(userIdOf("seed_apr02")), List.of(userIdOf("seed_apr03")));
        assertThat(approverSteps(formId)).as("自选依次 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("树内无 cc, 自选抄送链尾留痕 1 行").isEqualTo(1);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("AH07 绩效方案 = 两段指定成员依次 2 步 + 抄送 1 行, 批完终局")
    void perfPlanTwoSequenceNodes() {
        long formId = applyAdmin(2126, List.of(
                Map.of("k", "text", "v", "A 基地绩效方案"),
                Map.of("k", "text#2", "v", "A 作业基地"),
                Map.of("k", "text#3", "v", "客户集团")), null, null);
        assertThat(approverSteps(formId)).as("两段序签 2 步").isEqualTo(2);
        assertThat(signModes(formId)).as("依次签全 1").containsExactly(1, 1);
        assertThat(ccSteps(formId)).as("抄送 seed_apr02 1 行").isEqualTo(1);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ──── 夹具 ────

    /**
     * 引擎发起行政人事单 (ctrls 值件快照 + 附件一件; 自选树必须带 approverUserIds,
     * 自选抄送走请求 ccUserIds = appendSelfCc 链尾留痕; 七条无金额维不带 amount)
     */
    private long applyAdmin(int formType, List<Map<String, Object>> ctrls,
            List<Long> approverUserIds, List<Long> ccUserIds) {
        Map<String, Object> ext = new HashMap<>();
        ext.put("ctrls", ctrls);
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("reason", "行政人事流程集成测试");
        body.put("startDate", "2026-11-12");
        if (approverUserIds != null) {
            body.put("approverUserIds", approverUserIds.stream().map(String::valueOf).toList());
        }
        if (ccUserIds != null) {
            body.put("ccUserIds", ccUserIds.stream().map(String::valueOf).toList());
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
