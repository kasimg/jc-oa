package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * 员工标签条件维端到端 (刀2): 自定义型预设维恒含 empTag → 分支 conditions
 * {"dim":"empTag","values":[标签id]} —— 申请人 (经 hros_employee.sys_user_id 桥)
 * 挂该标签 = 命中分支, 未挂走 defaultNodes; 与节点选人 source=tag 同一份
 * hros_emp_label_rel 绑定表。
 */
class ApprovalEmpTagCondDimFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String LABEL_NAME = "刀2标签条件维测试";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    private long labelId;
    private int formType;

    @BeforeEach
    void seedLabelAndEmployee() {
        // 标签桩 (重跑幂等: 同名即复用; org 域唯一索引 uk_hros_employee_label_name)
        Long existing = jdbc.queryForObject("select coalesce((select id from hros_employee_label "
                + "where label_name = ? and deleted = false), 0)", Long.class, LABEL_NAME);
        labelId = existing == 0 ? insertLabel() : existing;
        // 申请人员工桩: 桥 sys_user_id 指 smoke 账号 (purgeFlowFixtures 已清 FLOW-% 员工)
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id, "
                + "position_id, hire_date, probation_months, work_status) "
                + "values ('FLOW-TAG-COND', '标签条件测试员工', 1, ?, ?, ?, '2026-01-01', 0, 2)",
                selfId(), deptTech, posDev);
        formType = Integer.parseInt(dataValue(post(SAVE_PATH, Map.of(
                "name", "刀2标签条件维冒烟", "controls", List.of("text"))), "formType"));
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_emp_label_rel where label_id = ?", labelId);
        jdbc.update("delete from hros_employee_label where id = ?", labelId);
        jdbc.update("delete from hros_employee where emp_no = 'FLOW-TAG-COND'");
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
    }

    @Test
    @DisplayName("ET01 申请人挂标签 = empTag 分支命中走分支审批人")
    void applicantWithTagHitsBranch() {
        saveDef(tagBranchTree(branchApproverId(), defaultApproverId()));
        bindLabel(selfId());
        long formId = apply();
        assertThat(stepApprover(formId)).as("挂标签命中 empTag 分支").isEqualTo(branchApproverId());
    }

    @Test
    @DisplayName("ET02 未挂标签 = empTag 分支不命中走 defaultNodes")
    void applicantWithoutLabelFallsToDefault() {
        saveDef(tagBranchTree(branchApproverId(), defaultApproverId()));
        long formId = apply();
        assertThat(stepApprover(formId)).as("未挂标签走默认列").isEqualTo(defaultApproverId());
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
                new ApprovalFlowDefSaveRequest(formType, "标签条件维冒烟", tree,
                        null, null, true));
        assertThat(saved.getId()).isNotNull();
    }

    /** empTag 分支树: 申请人挂标签 → 分支审批人; 未挂 → 默认列审批人 */
    private String tagBranchTree(long hitApprover, long defaultApprover) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"标签命中","priority":1,
                "conditions":[{"dim":"empTag","values":["%d"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(labelId, hitApprover, defaultApprover);
    }

    private long apply() {
        String resp = post(APPLY_PATH, Map.of(
                "formType", formType,
                "approverUserIds", List.of(String.valueOf(selfId())),
                "reason", "标签条件维冒烟",
                "startDate", "2026-02-01"));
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
