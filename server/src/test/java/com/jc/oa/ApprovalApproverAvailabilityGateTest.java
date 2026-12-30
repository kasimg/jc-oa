package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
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
 * F 刀「审批人可用性校验」集成钉 (2026-11-11 拍板方案 A): 链物化完成、steps 落库前,
 * APPROVER 行的人离职 (work_status=4)/停用 (status=1) 即拒 APR-1129 并点名全部不可用者
 * (员工姓名); 抄送行不拦 (降级不挡单); 无员工桥账号 (冒烟号) 不判在职只判启用, 既有链
 * 行为不回退。画布 members 快照 (保存时可用、提交时已离职) 是本刀原始场景, 单独钉一例。
 */
class ApprovalApproverAvailabilityGateTest extends PersonnelFlowTestSupport {

    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String REL_A = "apr_avail_rel_a";
    private static final String REL_B = "apr_avail_rel_b";
    private static final String NAME_A = "离职审批人甲";
    private static final String NAME_B = "离职审批人乙";
    private static final String EMP_NO_A = "APRAV-A";
    private static final String EMP_NO_B = "APRAV-B";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    @BeforeEach
    void ensureRelApprovers() {
        ensureRelApprover(REL_A, NAME_A, EMP_NO_A);
        ensureRelApprover(REL_B, NAME_B, EMP_NO_B);
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
        for (String username : List.of(REL_A, REL_B)) {
            jdbc.update("update sys_user set status = 0 where username = ?", username);
        }
        jdbc.update("delete from hros_employee where emp_no in (?, ?)", EMP_NO_A, EMP_NO_B);
        jdbc.update("delete from sys_user where username in (?, ?)", REL_A, REL_B);
    }

    @Test
    @DisplayName("在职审批人自选链发起 OK; 离职后同链拒 APR-1129 并点名员工姓名")
    void resignedApproverRejectedAndNamed() {
        int ft = newType("可用性在职回归");
        long relA = userIdOf(REL_A);
        assertThat(code(post(APPLY_PATH, base(ft, List.of(String.valueOf(relA))))))
                .as("在职 (work_status=2) 审批人正常发起").isEqualTo("OK");
        resign(REL_A);

        String rejected = post(APPLY_PATH, base(ft, List.of(String.valueOf(relA))));
        assertThat(code(rejected)).isEqualTo("APR-1129");
        assertThat(rejected).contains(NAME_A);
        assertThat(jdbc.queryForObject(
                "select count(*) from hros_approval_form where form_type = ?", Integer.class, ft))
                .as("拒在落库前: 不留表单行").isEqualTo(1);
    }

    @Test
    @DisplayName("画布 members 快照审批人停用: 定义链物化拒 APR-1129 (自选口 APR-1011 之外的兜底面)")
    void suspendedSnapshotApproverRejected() {
        int ft = newType("可用性停用回归");
        long relA = userIdOf(REL_A);
        saveDef(ft, membersTree(relA));
        jdbc.update("update sys_user set status = 1 where id = ?", relA);

        String rejected = post(APPLY_PATH, base(ft, List.of(String.valueOf(selfId()))));
        assertThat(code(rejected)).isEqualTo("APR-1129");
        assertThat(rejected).contains(NAME_A);
    }

    @Test
    @DisplayName("抄送人离职不拦单 (降级不挡); 审批位同人多不可用全部点名顿号连")
    void ccNotBlockedAndMultipleNamed() {
        int ft = newType("可用性抄送回归");
        long relA = userIdOf(REL_A);
        long relB = userIdOf(REL_B);
        Map<String, Object> withCc = new HashMap<>(base(ft, List.of(String.valueOf(selfId()))));
        withCc.put("ccUserIds", List.of(String.valueOf(relA)));
        assertThat(code(post(APPLY_PATH, withCc)))
                .as("离职者挂抄送位: 既有降级口径, 不挡单").isEqualTo("OK");
        resign(REL_A);
        resign(REL_B);

        String rejected = post(APPLY_PATH, base(ft,
                List.of(String.valueOf(relA), String.valueOf(relB), String.valueOf(selfId()))));
        assertThat(code(rejected)).isEqualTo("APR-1129");
        assertThat(rejected).contains(NAME_A).contains(NAME_B);
    }

    // ──── 夹具 ────

    /** 员工桥审批人 (照 ApprovalDeptLeaderFlowTest 桥夹具形状; work_status=2 正式在职, 重跑幂等) */
    private void ensureRelApprover(String username, String empName, String empNo) {
        if (userIdOf(username) == 0) {
            jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password,
                    must_change_password, created_at, updated_at, deleted)
                values (?, ?, 0, 0, ?, false, now(), now(), false)
                """, username, empName, passwordEncoder.encode("AprAvail123"));
        }
        long userId = userIdOf(username);
        Long existing = jdbc.queryForObject(
                "select count(*) from hros_employee where emp_no = ?", Long.class, empNo);
        if (existing == 0) {
            jdbc.update("""
                insert into hros_employee (emp_no, emp_name, sex, department_id, work_status,
                    sys_user_id, created_at, updated_at)
                values (?, ?, 1, ?, 2, ?, now(), now())
                """, empNo, empName, deptTech, userId);
        } else {
            jdbc.update("""
                update hros_employee set deleted = false, work_status = 2, sys_user_id = ?
                 where emp_no = ?
                """, userId, empNo);
        }
    }

    /** 离职 (work_status=4, 账号仍启用 —— 本刀原始场景: 挂职不动账号) */
    private void resign(String username) {
        jdbc.update("update hros_employee set work_status = 4 where sys_user_id = ?",
                userIdOf(username));
    }

    private void saveDef(int formType, String tree) {
        flowDefWriteService.save(new ApprovalFlowDefSaveRequest(formType,
                "可用性闸回归", tree, null, null, true));
    }

    /** 单节点 members 定义树 (画布自定义指定成员 = 保存时快照来源) */
    private String membersTree(long approver) {
        return """
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["%d"]}]
            """.formatted(approver);
    }

    private int newType(String name) {
        String saved = post("/api/approval/customtype/save",
                Map.of("name", name, "controls", List.of("text")));
        assertThat(code(saved)).isEqualTo("OK");
        return Integer.parseInt(dataValue(saved, "formType"));
    }

    /** 基础发起载荷 (无定义走自选链兜底; 有定义时定义树胜出) */
    private Map<String, Object> base(int formType, List<String> approverUserIds) {
        return Map.of(
                "formType", formType,
                "approverUserIds", approverUserIds,
                "reason", "可用性闸回归",
                "startDate", "2026-02-01");
    }

    private long userIdOf(String username) {
        Long id = jdbc.queryForObject(
                "select coalesce((select id from sys_user where username = ?), 0)",
                Long.class, username);
        return id == null ? 0 : id;
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
