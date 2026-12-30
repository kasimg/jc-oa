package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;

/**
 * V265 迁移形状端到端 (刀2 发起范围重构; 审批发起单源化刀重钉): 2121 (V240 种子行, 临时库
 * Flyway 全量含 V265) 树前置分叉组 = 发起人·部门含下级[SEED-TECH]。发起准入已拆 —— 商务部
 * 发起不再被拒 (原 APR-1094), 而是 initiator 条件未中走默认链, 技术部发起命中走分支链;
 * 两部门都可发起, 差异只在落链。2004 (dev 库运行期手工行, 无迁移/种子来源) 同一 UPDATE
 * 语句同构转换, 不在临时库重放。三型路由边界见 ApprovalInitiatorScopeFlowTest (IS01~IS07)。
 */
class ApprovalInitiatorMigrationFlowTest extends PersonnelFlowTestSupport {

    private static final String APPLY_PATH = "/api/approval/form/apply";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    private long techId;
    private long mktId;

    @BeforeEach
    void seedMigrationEmployee() throws Exception {
        // 2121 模板/流程行幂等补缺 (跨类污染自防, 照 AdminHrFlowsLaunchFlowTest 先例):
        // 只删 custom_type>=2000 不删 flow_def 的夹具类 (ComponentPreset/CustomCtrl) 同 fork
        // 先跑时卷走模板行, apply 撞类型闸 APR-1002
        reseedFrom("db/reseed/admin-hr-flows.sql");
        techId = idOf("select id from hros_department where serial_no = 'SEED-TECH' "
                + "and deleted = false");
        mktId = idOf("select id from hros_department where serial_no = 'SEED-MKT' "
                + "and deleted = false");
        // 冒烟账号员工桩挂商务部 (条件未中 → 默认链场景起点; FLOW- 段员工 support 物理清)
        jdbc.update("insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id, "
                + "position_id, hire_date, probation_months, work_status) "
                + "values ('FLOW-MIGR-SCOPE', '迁移语义测试员工', 1, ?, ?, ?, '2026-01-01', 0, 2)",
                selfId(), mktId, posDev);
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type = 2121 "
                + "and applicant_user_id = " + selfId() + ")");
        jdbc.update("delete from hros_approval_form where form_type = 2121 "
                + "and applicant_user_id = " + selfId());
        jdbc.update("delete from hros_employee where emp_no = 'FLOW-MIGR-SCOPE'");
    }

    @Test
    @DisplayName("MIG1 迁移产物形状: 顶层单分叉组, 分支=发起人·部门含下级[SEED-TECH], 双列=原链")
    void migratedTreeShape() {
        String tree = treeOf2121();
        assertThat(tree).contains("\"kind\": \"branch\"", "\"dim\": \"initiator\"",
                "\"initiatorKind\": 1", "\"" + techId + "\"");
    }

    @Test
    @DisplayName("MIG2 路由分流: 商务部发起走默认链 OK (原 APR-1094 已退役); 技术部发起走分支链 OK")
    void initiatorConditionRoutesPerDept() {
        // V240 树 userIds 引用 seed_apr01/02 (临时库无此账号折 null, 运行时叶闸会拒):
        // 补真账号 id 再判 —— 只动叶载荷, 迁移写入的分叉结构/initiator 条件原样参与判定
        jdbc.update("update hros_approval_flow_def set tree = ?::jsonb "
                + "where form_type = 2121 and deleted = false",
                treeOf2121().replace("\"userIds\": null", "\"userIds\": [\"" + selfId() + "\"]"));

        // 商务部员工: 发起条件只做路由, 未中走默认链, 不再拒发起 (原 APR-1094 退役)
        long mktForm = apply2121("非技术部发起 2121 = 条件未中走默认链");
        assertThat(approverSteps(mktForm)).as("默认链 = 原顶层链单审批节点").isEqualTo(1);

        // 技术部员工: 命中发起人条件走分支链 (分支/默认两链节点同构, 差异在 initiator 判定)
        moveEmployee(techId);
        long techForm = apply2121("技术部发起 2121 = 条件命中走分支链");
        assertThat(approverSteps(techForm)).as("分支链单审批节点").isEqualTo(1);
    }

    /** 2121 发起 (控件值带全), 断言 OK, 回新单 id */
    private long apply2121(String reason) {
        String resp = post(APPLY_PATH, payload2121(reason));
        assertThat(code(resp)).as(reason).isEqualTo("OK");
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /** 单据链上审批节点数 (node_kind=1) */
    private int approverSteps(long formId) {
        Integer n = jdbc.queryForObject("select count(*) from hros_approval_step "
                + "where form_id = ? and node_kind = 1", Integer.class, formId);
        return n == null ? 0 : n;
    }

    // ──── 夹具 ────

    private String treeOf2121() {
        return jdbc.queryForObject(
                "select tree::text from hros_approval_flow_def where form_type = 2121 "
                        + "and deleted = false", String.class);
    }

    /** 2121 发起载荷 (三 textarea 必填控件带全; approverUserIds 空走树链) */
    private Map<String, Object> payload2121(String reason) {
        Map<String, Object> body = new HashMap<>(Map.of(
                "formType", 2121,
                "approverUserIds", List.of(),
                "reason", reason));
        body.put("ext", "{\"ctrls\":[{\"k\":\"textarea\",\"v\":\"1\"},"
                + "{\"k\":\"textarea#2\",\"v\":\"1\"},{\"k\":\"textarea#3\",\"v\":\"1\"}]}");
        return body;
    }

    /** 冒烟员工档案换部门 (场景切换; 无档案行不动) */
    private void moveEmployee(Long departmentId) {
        jdbc.update("update hros_employee set department_id = ? "
                + "where emp_no = 'FLOW-MIGR-SCOPE' and deleted = false", departmentId);
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
