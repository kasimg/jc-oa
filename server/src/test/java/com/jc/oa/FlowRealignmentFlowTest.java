package com.jc.oa;

import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import java.time.LocalDateTime;
import java.util.HashMap;
import static org.assertj.core.api.Assertions.assertThat;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 刀6 内置流程重配端到端 (V241): 转正2/离职3 UPDATE 形状守卫后新树、公出10/出差11/
 * 加班12/补卡13 首配树 —— 六条链步数/mode/标签分支命中断言; 加班嵌套子分支 =
 * 引擎嵌套 branch 实树首例背书 (parser/resolver 递归能力在, 实树零先例 —— 本类即背书)。
 * 「申请人 ∈ 某群体」条件全折 empTag 标签维 (V241 段一四标签)。
 */
class FlowRealignmentFlowTest extends PersonnelApprovalTestSupport {

    private static final String LABEL_REL_SQL = """
        insert into hros_emp_label_rel (label_id, employee_id)
        select l.id, e.id
          from hros_employee_label l
          join hros_employee e on e.deleted = false and e.sys_user_id = ?
         where l.label_name = ? and l.deleted = false
           and not exists (select 1 from hros_emp_label_rel r
                            where r.label_id = l.id and r.employee_id = e.id and r.deleted = false)
        """;

    /** smoke 桩绑标签 (empTag 条件命中用; smoke 员工桩由具体用例自建或复用既有行) */
    private void bindLabel(String labelName) {
        bindLabelOfUser(selfId(), labelName);
    }

    /** 指定 sys_user 绑标签 (seed 桩场景: seed_apr01 已绑运营组长组/运营特批组, 追绑不冲突) */
    private void bindLabelOfUser(long sysUserId, String labelName) {
        jdbc.update("delete from hros_emp_label_rel where employee_id in "
                + "(select id from hros_employee where sys_user_id = ?) and label_id in "
                + "(select id from hros_employee_label where label_name = ?)", sysUserId, labelName);
        jdbc.update(LABEL_REL_SQL, sysUserId, labelName);
    }

    /** 加班须提前申请 (OT08) 对比「现在」: 用例日期取明日, 不随固定日历漂移 */
    private static String futureDay() {
        return OaTime.DATE.format(OaTime.today().plusDays(1));
    }

    @AfterEach
    void releaseClock() {
        OaTime.pinForTest(null);
    }

    /** smoke 员工桩 (桥 sys_user_id → hros_employee; empTag 桥接必需) */
    @BeforeEach
    void ensureSmokeEmployeeBridge() throws Exception {
        // V241 种入行 (标签四枚 + 重配 2/3 + 首配 10~13 定义) 幂等补缺 (2026-11-12 跨类
        // 污染同债): 公出 10 型定义被「密闭夹具」类清场后, 本类 RA03 钉种入形状即红
        reseedFrom("db/reseed/approval-realignment.sql");
        jdbc.update("""
            insert into hros_employee (emp_no, emp_name, sex, sys_user_id, department_id,
                position_id, hire_date, probation_months, work_status)
            select 'FLOW-REALIGN-BRIDGE', '重配桥接员工', 1, ?, ?, ?, '2026-01-01', 0, 2
            where not exists (select 1 from hros_employee where sys_user_id = ? and deleted = false)
            """, selfId(), deptTech, posDev, selfId());
    }

    // ── 转正 2: 自选依次单节点 ──

    @Test
    @DisplayName("RA01 转正重配 = 申请人自选依次 1 步 (V241 UPDATE 后)")
    void realignFormalApplicantChoice() {
        long formId = applyCenter(2, Map.of(), "2026-11-01");
        assertThat(approverSteps(formId)).as("自选 1 步").isEqualTo(1);
        assertThat(signModes(formId)).as("依次").containsExactly(1);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ── 离职 3: 常州标签分支 ──

    @Test
    @DisplayName("RA02 离职默认分支 = 自选 1 步 + cc 3 行; 常州标签分支 cc 1 行")
    void realignResignBranches() {
        long formId = applyCenter(3, Map.of("remark", "分支回归测试"), "2026-11-01");
        assertThat(approverSteps(formId)).as("默认自选 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("默认 cc 3 行").isEqualTo(3);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ── 公出 10: 默认自选 1 步 + cc 3 行 ──

    @Test
    @DisplayName("RA03 公出首配 = 默认自选 1 步 + cc 3 行")
    void realignOutingDefault() {
        long formId = applyCenter(10, Map.of(), "2026-11-01");
        assertThat(approverSteps(formId)).as("自选 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("cc 3 行").isEqualTo(3);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ── 出差 11: 员工组标签 → 会签 3 行 all ──

    @Test
    @DisplayName("RA04 出差员工组标签命中 = 会签 3 行 all, 批三人终局")
    void realignTripStaffTagCounterSign() {
        bindLabel("员工组");
        long formId = applyCenterEnd(11, Map.of(), "2026-11-01", "2026-11-02");
        assertThat(approverSteps(formId)).as("会签 3 行").isEqualTo(3);
        assertThat(signModes(formId)).as("全 all(3)").containsExactly(3, 3, 3);
        approveAllPending(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ── 加班 12: 嵌套子分支 (引擎嵌套 branch 实树首例背书) ──

    @Test
    @DisplayName("RA05 加班默认分支 = 自选 1 步 + cc 3 行")
    void realignOvertimeDefault() {
        long formId = applyCenterEnd(12, Map.of(), futureDay(), futureDay());
        assertThat(approverSteps(formId)).as("自选 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("cc 3 行").isEqualTo(3);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    @Test
    @DisplayName("RA06 加班常州标签进嵌套子默认 = 或签 3 + 指定 1 + cc 1 (嵌套 branch 背书)")
    void realignOvertimeNestedSubBranch() {
        bindLabel("常州嘉创知源");
        long formId = applyCenterEnd(12, Map.of(), futureDay(), futureDay());
        assertThat(approverSteps(formId)).as("嵌套子默认: 或签 3 + 指定 1").isEqualTo(4);
        assertThat(ccSteps(formId)).as("子 cc 1 行").isEqualTo(1);
        approveAllPending(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ── 补卡 13: 常州标签指定 1 步 ──

    @Test
    @DisplayName("RA07 补卡常州标签 = 指定 seed_apr01 1 步 + cc 1 行 (发起人 seed_apr01: 测试库 8-04 有排班先例)")
    void realignPatchCardChangzhouBranch() {
        OaTime.pinForTest(LocalDateTime.of(2026, 8, 4, 12, 0));
        ensureDemoGroupMember();
        bindLabelOfUser(idOf("select id from sys_user where username = 'seed_apr01'"),
                "常州嘉创知源");
        long formId = applyCenterAs("seed_apr01", 13,
                Map.of("workDate", "2026-08-04", "punchedAt", "2026-08-04 18:00:00"), "2026-08-04");
        // 刀5 补卡改版: 卡类型不收前端, 18:00 就近下班锚推导 punchType=2 随单落库
        Map<String, Object> ext = OaJsonb.readMap(jdbc.queryForObject(
                "select ext from hros_approval_form where id = ?", String.class, formId));
        assertThat(ext.get("punchType")).as("18:00 就近下班卡").isEqualTo(2);
        assertThat(approverSteps(formId)).as("指定 1 步").isEqualTo(1);
        assertThat(ccSteps(formId)).as("cc 1 行").isEqualTo(1);
        approveToEnd(formId);
        assertThat(formStatus(formId)).isEqualTo(2);
    }

    // ── 夹具 ──

    /** 演示组复位: RA07 依赖 V109 种入的 SEED-P001 ∈ 演示考勤组; 前序考勤用例 cleanTables
     *  物理清组/成员/班次 (ReportSettleFlowTest 需空考勤配置), 组与班次没了只补成员补不回 —
     *  例前幂等重建: 组 V109 形状 (固定班, 位图 31) + V144 派生班次名「演示考勤组 班次」
     *  (09:00-18:00 午休 12:00-13:00) + 成员挂接; 已存在则跳过 */
    private void ensureDemoGroupMember() {
        jdbc.update("""
                insert into hros_att_shift (name, shift_type, work_start, work_end,
                                            rest_start, rest_end, work_hours)
                select '演示考勤组 班次', 1, '09:00', '18:00', '12:00', '13:00', 8
                 where not exists (select 1 from hros_att_shift
                                    where name = '演示考勤组 班次' and deleted = false)
                """);
        jdbc.update("""
                insert into hros_att_group (name, workdays, attendance_type, shift_id, enabled)
                select '演示考勤组', 31, 1,
                       (select id from hros_att_shift
                         where name = '演示考勤组 班次' and deleted = false limit 1), true
                 where not exists (select 1 from hros_att_group
                                    where name = '演示考勤组' and deleted = false)
                """);
        jdbc.update("""
                update hros_att_group g
                   set shift_id = (select id from hros_att_shift
                                    where name = '演示考勤组 班次' and deleted = false limit 1)
                 where g.name = '演示考勤组' and g.deleted = false and g.shift_id is null
                """);
        jdbc.update("""
                insert into hros_att_group_member (group_id, employee_id)
                select g.id, e.id from hros_att_group g, hros_employee e
                 where g.name = '演示考勤组' and g.deleted = false
                   and e.emp_no = 'SEED-P001' and e.deleted = false
                   and not exists (select 1 from hros_att_group_member m
                                    where m.employee_id = e.id and m.deleted = false)
                """);
    }

    /** 多人节点 (会签/或签) 指针双写恒 null (ApprovalActSupport.pointerToSeq) ——
     * approveToEnd 的单行指针口径不适用: 每轮批最小 seq 未处理行首行, 链走完断言终局 */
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

    /** 加班型带止日发起 (APR-1004: 加班 endDate 必填) */
    private long applyCenterEnd(int formType, Map<String, Object> ext, String startDate,
            String endDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("reason", "重配集成测试");
        body.put("startDate", startDate);
        body.put("endDate", endDate);
        body.put("approverUserIds", List.of(String.valueOf(seedApproverId())));
        if (!ext.isEmpty()) {
            body.put("ext", OaJsonb.write(ext));
        }
        String resp = post("/api/approval/form/apply", body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    /** 指定账号会话发起 (补卡排班依赖: seed_apr01 挂演示考勤组, 测试库 8-04 有排班先例) */
    private long applyCenterAs(String username, int formType, Map<String, Object> ext,
            String startDate) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", formType);
        body.put("reason", "重配集成测试");
        body.put("startDate", startDate);
        body.put("approverUserIds", List.of(String.valueOf(seedApproverId())));
        if (!ext.isEmpty()) {
            body.put("ext", OaJsonb.write(ext));
        }
        String resp = postAs(loginSession(username, "Approve2026"), "/api/approval/form/apply", body);
        assertOk(resp);
        return Long.parseLong(dataValue(resp, "form.id"));
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    private int approverSteps(long formId) {
        Integer n = jdbc.queryForObject(
                "select count(*) from hros_approval_step where form_id = ? and node_kind = 1",
                Integer.class, formId);
        return n == null ? 0 : n;
    }

    private int ccSteps(long formId) {
        Integer n = jdbc.queryForObject(
                "select count(*) from hros_approval_step where form_id = ? and node_kind = 2",
                Integer.class, formId);
        return n == null ? 0 : n;
    }

    private List<Integer> signModes(long formId) {
        return jdbc.queryForList(
                "select sign_mode from hros_approval_step where form_id = ? and node_kind = 1 "
                        + "order by seq", Integer.class, formId);
    }
}
