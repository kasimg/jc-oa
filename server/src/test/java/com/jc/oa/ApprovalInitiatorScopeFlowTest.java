package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 发起人条件路由端到端 (审批发起单源化刀: 原刀2 发起准入已拆): initiator 维此后只做路由
 * 分流 —— 命中走该分支节点链, 未命中顺延/兜底 defaultNodes, 任何组合都不再拦发起 (APR-1094
 * 退役)。三型命中: 1 部门含下级 (祖先链相交) / 2 标签 / 3 成员, values 多值 OR。
 * 存量迁移 (V265 转换 2121) 语义见 ApprovalInitiatorMigrationFlowTest。
 */
@Tag("data-safety")
class ApprovalInitiatorScopeFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String LABEL_NAME = "刀2发起人准入测试标签";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    private long parentDeptId;
    private long childDeptId;
    private long labelId;
    private int formType;

    @BeforeEach
    void seedOrgAndEmployee() {
        // 父子部门桩: 申请人挂子部门, 链 = [子, 父, ...] (含下级口径由此验证)
        jdbc.update("delete from hros_department where serial_no in "
                + "('FLOW-INIT-P', 'FLOW-INIT-C')");
        jdbc.update("insert into hros_department (serial_no, name, category, status) "
                + "values ('FLOW-INIT-P', '发起准入父部门', 6, 2)");
        parentDeptId = idOf("select id from hros_department where serial_no = 'FLOW-INIT-P'");
        jdbc.update("insert into hros_department (serial_no, name, category, status, parent_id) "
                + "values ('FLOW-INIT-C', '发起准入子部门', 6, 2, ?)", parentDeptId);
        childDeptId = idOf("select id from hros_department where serial_no = 'FLOW-INIT-C'");
        // 申请人员工桩挂子部门 (purgeFlowFixtures 已清 FLOW-% 员工)
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id, "
                + "position_id, hire_date, probation_months, work_status) "
                + "values ('FLOW-INIT-SCOPE', '发起准入测试员工', 1, ?, ?, ?, '2026-01-01', 0, 2)",
                selfId(), childDeptId, posDev);
        // 标签桩 (重跑幂等: 同名即复用)
        Long existing = jdbc.queryForObject("select coalesce((select id from hros_employee_label "
                + "where label_name = ? and deleted = false), 0)", Long.class, LABEL_NAME);
        labelId = existing == 0 ? insertLabel() : existing;
        formType = Integer.parseInt(dataValue(post(SAVE_PATH, Map.of(
                "name", "刀2发起人准入冒烟", "controls", List.of("amount"))), "formType"));
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_emp_label_rel where label_id = ?", labelId);
        jdbc.update("delete from hros_employee_label where id = ?", labelId);
        jdbc.update("delete from hros_employee where emp_no = 'FLOW-INIT-SCOPE'");
        // 只清本类自建冒烟型 (按名圈行): >= 2000 全段清会误删 V240 迁移种子行
        // (2121 是 V265 迁移语义测试的夹具, 2100 报销预设同理不触)
        String own = "select form_type from hros_approval_custom_type "
                + "where name = '刀2发起人准入冒烟'";
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type in (" + own + "))");
        jdbc.update("delete from hros_approval_form where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_flow_def where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_custom_type where form_type in (" + own + ")");
        jdbc.update("delete from hros_department where serial_no in "
                + "('FLOW-INIT-P', 'FLOW-INIT-C')");
    }

    @Test
    @DisplayName("IS01 第一层无发起人条件 = 全员; dept 维分支命中走分支节点 (路由照旧)")
    void noInitiatorMeansEveryone() {
        saveDef(deptBranchTree());
        long formId = apply(null);
        assertThat(stepApprover(formId)).as("dept 维分支命中, 路由不变")
                .isEqualTo(branchApproverId());
    }

    @Test
    @DisplayName("IS02 发起人·部门未命中 = 不拦发起, 顺延 defaultNodes (原 APR-1094 退役)")
    void initiatorMissFallsThroughToDefault() {
        saveDef(initiatorTree(1, List.of(String.valueOf(deptMkt)), null));
        long formId = apply("500");
        assertThat(stepApprover(formId))
                .as("发起人条件只路由: 未命中走默认列, 不拒发起").isEqualTo(defaultApproverId());
    }

    @Test
    @DisplayName("IS03 发起人·父部门链命中; 分支金额未中顺延兜底默认列 (AND/顺延不变)")
    void deptChainHitRoutesButAmountFallsThrough() {
        saveDef(initiatorTree(1, List.of(String.valueOf(parentDeptId)), "1000"));
        long formId = apply("500");
        assertThat(stepApprover(formId))
                .as("发起人命中但金额 500<1000, AND 未中顺延默认列").isEqualTo(defaultApproverId());
    }

    @Test
    @DisplayName("IS04 A=发起人·部门+金额≥1000 / B=发起人·标签: 两分支都未全中, 路由走默认列")
    void initiatorBranchConditionsOnlyRoute() {
        String tree = """
            [{"kind":"branch",
              "branches":[
                {"name":"A","priority":1,
                 "conditions":[{"dim":"initiator","initiatorKind":1,"values":["%d"]},
                               {"dim":"amount","op":2,"value":1000}],
                 "nodes":[{"kind":"approver","mode":"any","source":"members",
                   "userIds":["%d"]}]},
                {"name":"B","priority":2,
                 "conditions":[{"dim":"initiator","initiatorKind":2,"values":["%d"]}],
                 "nodes":[{"kind":"approver","mode":"any","source":"members",
                   "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(parentDeptId, branchApproverId(), labelId,
                branchApproverId(), defaultApproverId());
        saveDef(tree);
        long formId = apply("500");
        assertThat(stepApprover(formId))
                .as("路由: A 金额未中 → B 标签未中 → 兜底默认列").isEqualTo(defaultApproverId());
    }

    @Test
    @DisplayName("IS05 深层 initiator 条件参与路由求值 (命中/未命中各走各的列)")
    void deepInitiatorRoutesByHit() {
        saveDef(deepInitiatorTree(String.valueOf(defaultApproverId())));
        long miss = apply(null);
        assertThat(stepApprover(miss)).as("深层成员型未命中走深层默认列")
                .isEqualTo(branchApproverId());

        saveDef(deepInitiatorTree(String.valueOf(selfId())));
        long hit = apply(null);
        assertThat(stepApprover(hit)).as("深层成员型命中走深层分支")
                .isEqualTo(defaultApproverId());
    }

    @Test
    @DisplayName("IS06 发起人 values 多值 OR: 命中任一即走分支节点")
    void multiValuesHitAny() {
        saveDef(initiatorTree(1, List.of(String.valueOf(deptMkt), String.valueOf(parentDeptId)),
                null));
        long formId = apply("500");
        assertThat(stepApprover(formId))
                .as("值集 [无关部门, 父部门], 链命中父部门任一即中分支").isEqualTo(branchApproverId());
    }

    @Test
    @DisplayName("IS07 发起人·标签型: 绑定标签前走默认列, 绑定后走分支 (与 empTag 维同源)")
    void tagKindRoutesByBinding() {
        saveDef(initiatorTree(2, List.of(String.valueOf(labelId)), null));
        assertThat(stepApprover(apply(null)))
                .as("未绑标签 = 条件未中, 走默认列").isEqualTo(defaultApproverId());
        bindLabel(selfId());
        assertThat(stepApprover(apply(null)))
                .as("标签型与 empTag 维同源: 绑定即命中走分支").isEqualTo(branchApproverId());
    }

    // ──── 夹具 ────

    private long insertLabel() {
        jdbc.update("insert into hros_employee_label (label_name, disabled, employee_number) "
                + "values (?, false, 0)", LABEL_NAME);
        return idOf("select id from hros_employee_label where label_name = '" + LABEL_NAME
                + "' and deleted = false");
    }

    private void bindLabel(long sysUserId) {
        jdbc.update("insert into hros_emp_label_rel (label_id, employee_id) "
                + "select ?, id from hros_employee where sys_user_id = ? and deleted = false",
                labelId, sysUserId);
    }

    private void saveDef(String tree) {
        ApprovalFlowDefEntity saved = flowDefWriteService.save(
                new ApprovalFlowDefSaveRequest(formType, "发起人准入冒烟", tree, null, null, true));
        assertThat(saved.getId()).isNotNull();
    }

    /** IS01 树: 第一层 dept 维分支 (无任何 initiator 条件 = 全体) */
    private String deptBranchTree() {
        return """
            [{"kind":"branch",
              "branches":[{"name":"子部门","priority":1,
                "conditions":[{"dim":"dept","values":["%d"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(childDeptId, branchApproverId(), defaultApproverId());
    }

    /** 单发起人分支树: initiator(kind/values) [+amount op2 阈值] 命中走分支审批人, 默认列另一人 */
    private String initiatorTree(int kind, List<String> values, String amountOver) {
        String initiator = String.format(
                "{\"dim\":\"initiator\",\"initiatorKind\":%d,\"values\":[\"%s\"]}",
                kind, String.join("\",\"", values));
        String conditions = amountOver == null ? initiator
                : initiator + String.format(",{\"dim\":\"amount\",\"op\":2,\"value\":%s}", amountOver);
        return """
            [{"kind":"branch",
              "branches":[{"name":"发起人","priority":1,
                "conditions":[%s],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(conditions, branchApproverId(), defaultApproverId());
    }

    /** 深层树: 第一层 dept 维分支 (无 initiator) → 内嵌第二层分支点配 initiator·成员[memberId] */
    private String deepInitiatorTree(String memberId) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"第一层部门","priority":1,
                "conditions":[{"dim":"dept","values":["%d"]}],
                "nodes":[{"kind":"branch",
                  "branches":[{"name":"深层发起人","priority":1,
                    "conditions":[{"dim":"initiator","initiatorKind":3,"values":["%s"]}],
                    "nodes":[{"kind":"approver","mode":"any","source":"members",
                      "userIds":["%d"]}]}],
                  "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                    "userIds":["%d"]}]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(childDeptId, memberId, defaultApproverId(),
                branchApproverId(), defaultApproverId());
    }

    private Map<String, Object> base(String amount) {
        Map<String, Object> body = new HashMap<>(Map.of(
                "formType", formType,
                "approverUserIds", List.of(String.valueOf(selfId())),
                "reason", "发起人准入冒烟",
                "startDate", "2026-02-01"));
        if (amount != null) {
            body.put("amount", amount);
        }
        return body;
    }

    private long apply(String amount) {
        String resp = post(APPLY_PATH, base(amount));
        assertThat(code(resp)).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    private long branchApproverId() {
        return idOf("select id from sys_user where username = 'seed_apr01'");
    }

    private long defaultApproverId() {
        return idOf("select id from sys_user where username = 'seed_apr02'");
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    private Long stepApprover(long formId) {
        return jdbc.queryForObject(
                "select approver_user_id from hros_approval_step where form_id = ? and node_kind = 1",
                Long.class, formId);
    }
}
