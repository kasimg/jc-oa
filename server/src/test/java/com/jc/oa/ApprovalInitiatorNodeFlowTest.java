package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

/**
 * 发起申请节点端到端 (审批流设计器刀3): 树首 {kind:"initiator", initiatorKind, values}
 * 三型准入 (1 部门含下级 / 2 标签 / 3 指定成员, 多值 OR) + 存量无节点/values 空 = 全部 +
 * 位置与载荷闸 (至多一个 / 须首位 / kind 越界 / values 形状) + 求值不物化 (不落 step)。
 * 与 initiator **条件维** (只做路由分流, ApprovalInitiatorScopeFlowTest IS01~IS07) 正交。
 */
class ApprovalInitiatorNodeFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String LABEL_NAME = "刀3发起节点测试标签";
    private static final String OTHER_USER = "ini_node_other";
    private static final String OTHER_PASSWORD = "IniNode123";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    private long parentDeptId;
    private long childDeptId;
    private long labelId;
    private long otherUserId;
    private int formType;

    @BeforeEach
    void seedOrgAndEmployee() {
        jdbc.update("delete from hros_department where serial_no in ('INI-NODE-P', 'INI-NODE-C')");
        jdbc.update("insert into hros_department (serial_no, name, category, status) "
                + "values ('INI-NODE-P', '发起节点父部门', 6, 2)");
        parentDeptId = idOf("select id from hros_department where serial_no = 'INI-NODE-P'");
        jdbc.update("insert into hros_department (serial_no, name, category, status, parent_id) "
                + "values ('INI-NODE-C', '发起节点子部门', 6, 2, ?)", parentDeptId);
        childDeptId = idOf("select id from hros_department where serial_no = 'INI-NODE-C'");
        // 当前会话账号挂子部门 (祖先链命中用); 另一账号挂技术部 (无关部门桩)
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id, "
                + "position_id, hire_date, probation_months, work_status) "
                + "values ('FLOW-INI-NODE', '发起节点测试员工', 1, ?, ?, ?, '2026-01-01', 0, 2)",
                selfId(), childDeptId, posDev);
        otherUserId = ensureUser(OTHER_USER, "发起节点无关员工", OTHER_PASSWORD);
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id, "
                + "position_id, hire_date, probation_months, work_status) "
                + "values ('FLOW-INI-OTHER', '发起节点无关员工', 1, ?, ?, ?, '2026-01-01', 0, 2)",
                otherUserId, deptTech, posDev);
        Long existing = jdbc.queryForObject("select coalesce((select id from hros_employee_label "
                + "where label_name = ? and deleted = false), 0)", Long.class, LABEL_NAME);
        labelId = existing == 0 ? insertLabel() : existing;
        formType = Integer.parseInt(dataValue(post(SAVE_PATH, Map.of(
                "name", "刀3发起节点冒烟", "controls", List.of("amount"))), "formType"));
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_emp_label_rel where label_id = ?", labelId);
        jdbc.update("delete from hros_employee_label where id = ?", labelId);
        jdbc.update("delete from hros_employee where emp_no like 'FLOW-INI-%'");
        String own = "select form_type from hros_approval_custom_type "
                + "where name = '刀3发起节点冒烟'";
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type in (" + own + "))");
        jdbc.update("delete from hros_approval_form where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_flow_def where form_type in (" + own + ")");
        jdbc.update("delete from hros_approval_custom_type where form_type in (" + own + ")");
        jdbc.update("delete from hros_department where serial_no in ('INI-NODE-P', 'INI-NODE-C')");
    }

    // ==== 存量与缺省 = 全部 ====

    @Test
    @DisplayName("IN01 存量树无 initiator 节点 = 任何人可发起 (零迁移不回归)")
    void legacyTreeWithoutNodeAllowsEveryone() {
        saveDef(approverTree());
        assertThat(code(applyAs(selfId()))).isEqualTo("OK");
    }

    @Test
    @DisplayName("IN02 initiator 节点 values 空 = 全部可发起 (默认全部)")
    void emptyValuesAllowsEveryone() {
        saveDef(initiatorTree(3, List.of()));
        assertThat(code(applyAs(selfId()))).isEqualTo("OK");
    }

    @Test
    @DisplayName("IN03 values 键缺省 = 全部可发起 (读取折空)")
    void missingValuesKeyAllowsEveryone() {
        saveDef("[{\"kind\":\"initiator\",\"initiatorKind\":3},"
                + "{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\""
                + approverId() + "\"]}]");
        assertThat(code(applyAs(selfId()))).isEqualTo("OK");
    }

    // ==== 三型准入 ====

    @Test
    @DisplayName("IN04 指定成员命中通过 / 未命中拒 APR-1094 且文案「该审批类型未向您开放发起」")
    void memberKindPassesOrRejects() {
        saveDef(initiatorTree(3, List.of(String.valueOf(selfId()))));
        assertThat(code(applyAs(selfId()))).isEqualTo("OK");

        String denied = applyAs(otherUserId);
        assertThat(code(denied)).isEqualTo("APR-1094");
        assertThat(denied).contains("该审批类型未向您开放发起");
    }

    @Test
    @DisplayName("IN05 部门含下级: 子部门员工通过 (祖先链命中) / 无关部门拒")
    void deptKindUsesAncestorChain() {
        saveDef(initiatorTree(1, List.of(String.valueOf(parentDeptId))));
        assertThat(code(applyAs(selfId()))).as("子部门员工祖先链含父部门").isEqualTo("OK");
        assertThat(code(applyAs(otherUserId))).as("技术部不在父部门子树内").isEqualTo("APR-1094");
    }

    @Test
    @DisplayName("IN06 标签型: 绑标签者通过 / 未绑者拒")
    void tagKindUsesLabelBinding() {
        saveDef(initiatorTree(2, List.of(String.valueOf(labelId))));
        assertThat(code(applyAs(selfId()))).as("未绑标签 = 未命中").isEqualTo("APR-1094");
        bindLabel(selfId());
        assertThat(code(applyAs(selfId()))).as("绑定后命中").isEqualTo("OK");
    }

    @Test
    @DisplayName("IN07 指定成员多值 OR: 值集含当前人即通过")
    void memberKindMultiValuesOr() {
        saveDef(initiatorTree(3,
                List.of(String.valueOf(otherUserId), String.valueOf(selfId()))));
        assertThat(code(applyAs(selfId()))).isEqualTo("OK");
    }

    // ==== 位置与载荷闸 ====

    @Test
    @DisplayName("IN08 位置闸: 第 2 位 / 两个节点 / kind 越界 / values 非数组 / values 非字符串 各自保存拒")
    void positionAndPayloadGatesRejected() {
        assertSaveRejected("[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\","
                + "\"userIds\":[\"1\"]},"
                + "{\"kind\":\"initiator\",\"initiatorKind\":3,\"values\":[\"1\"]}]");
        assertSaveRejected("[{\"kind\":\"initiator\",\"initiatorKind\":3,\"values\":[\"1\"]},"
                + "{\"kind\":\"initiator\",\"initiatorKind\":3,\"values\":[\"1\"]},"
                + "{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\"1\"]}]");
        assertSaveRejected("[{\"kind\":\"initiator\",\"initiatorKind\":4,\"values\":[\"1\"]},"
                + "{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\"1\"]}]");
        assertSaveRejected("[{\"kind\":\"initiator\",\"initiatorKind\":3,\"values\":\"张三\"},"
                + "{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\"1\"]}]");
        assertSaveRejected("[{\"kind\":\"initiator\",\"initiatorKind\":3,\"values\":[1,2]},"
                + "{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\"1\"]}]");
    }

    @Test
    @DisplayName("IN09 求值不物化: 链长与无节点树一致, step 无 initiator 相关行/无空审批人")
    void initiatorNodeNeverMaterializes() {
        saveDef(approverTree());
        long plainSteps = stepCount(applyAs(selfId()));

        saveDef(initiatorTree(3, List.of(String.valueOf(selfId()))));
        String applied = applyAs(selfId());
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        assertThat(stepCount(formId)).as("链长与无节点时一致").isEqualTo(plainSteps);
        assertThat(jdbc.queryForObject("select count(*) from hros_approval_step "
                + "where form_id = ? and node_kind not in (1, 2)", Integer.class, formId))
                .as("step 上无 initiator 相关行").isZero();
        assertThat(jdbc.queryForObject("select count(*) from hros_approval_step "
                + "where form_id = ? and approver_user_id is null", Integer.class, formId))
                .as("无空审批人行").isZero();
    }

    // ==== 夹具 ====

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
        assertThat(flowDefWriteService.save(new ApprovalFlowDefSaveRequest(
                formType, "发起节点冒烟", tree, null, null, true)).getId()).isNotNull();
    }

    private void assertSaveRejected(String tree) {
        assertThatThrownBy(() -> flowDefWriteService.save(new ApprovalFlowDefSaveRequest(
                formType, "发起节点冒烟", tree, null, null, true)))
                .hasMessageContaining("流程定义非法");
    }

    /** 无发起节点树 (回归对照) */
    private String approverTree() {
        return "[{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\""
                + approverId() + "\"]}]";
    }

    /** 树首发起节点 + 单审批叶 */
    private String initiatorTree(int kind, List<String> values) {
        String csv = values.stream().map(v -> "\"" + v + "\"").collect(Collectors.joining(","));
        return "[{\"kind\":\"initiator\",\"initiatorKind\":" + kind + ",\"values\":[" + csv + "]},"
                + "{\"kind\":\"approver\",\"mode\":\"any\",\"source\":\"members\",\"userIds\":[\""
                + approverId() + "\"]}]";
    }

    /** 以指定申请人身份发起, 返回原始响应体 (业务失败也 200, 断言交给 code) */
    private String applyAs(long applicantUserId) {
        Map<String, Object> body = new HashMap<>(Map.of(
                "formType", formType,
                "approverUserIds", List.of(String.valueOf(selfId())),
                "reason", "发起节点冒烟",
                "startDate", "2026-02-01"));
        String session = applicantUserId == selfId() ? cookie
                : loginSession(OTHER_USER, OTHER_PASSWORD);
        return postAs(session, APPLY_PATH, body);
    }

    private long stepCount(String applied) {
        return stepCount(Long.parseLong(dataValue(applied, "form.id")));
    }

    private long stepCount(long formId) {
        Long n = jdbc.queryForObject("select count(*) from hros_approval_step where form_id = ?",
                Long.class, formId);
        return n == null ? 0 : n;
    }

    private long approverId() {
        return idOf("select id from sys_user where username = 'seed_apr01'");
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    private String postAs(String session, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, session);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
