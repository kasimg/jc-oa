package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.common.base.handler.OaJsonb;
import java.time.LocalDate;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 离职本人发起 (刀⑤ T1/T5/T6/T7/T8): 审批中心发起的离职员工 = 当前发起人 (服务器权威写入),
 * 客户端传他人拒 APR-1141, 未绑档案拒 APR-1140 (原句); 手机端无 ext 也建单 (员工=发起人);
 * 重提同闸; 本人发起不记原因类别, 原因文字/备注进离职单说明/备注栏。
 */
class ApprovalResignSelfFlowTest extends PersonnelApprovalTestSupport {

    private static final String UNBOUND_USER = "resign_unbound";

    private long emp;
    private long otherEmp;
    private String lastDay;

    @BeforeEach
    void seedEmployeesAndBindSelf() {
        emp = onboard("FLOW-SELF-RESIGN", "本人离职员工", 0, LocalDate.of(2026, 1, 1));
        otherEmp = onboard("FLOW-OTHER-RESIGN", "他人离职员工", 0, LocalDate.of(2026, 1, 1));
        lastDay = OaTime.DATE.format(OaTime.today().plusDays(5));
        // 刀⑤ D28: 当前会话账号绑到本人档案 (其余用例按需解绑)
        jdbc.update("update hros_employee set sys_user_id = ? where id = ?", selfId(), emp);
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    /** 本人发起请求体 (ext 可空 = 手机端形态) */
    private Map<String, Object> body(Map<String, Object> ext) {
        Map<String, Object> body = new HashMap<>();
        body.put("formType", 3);
        body.put("reason", "本人离职集成测试");
        body.put("startDate", lastDay);
        body.put("approverUserIds", List.of(String.valueOf(seedApproverId())));
        if (ext != null) {
            body.put("ext", OaJsonb.write(ext));
        }
        return body;
    }

    private String extOf(long formId) {
        return jdbc.queryForObject("select ext from hros_approval_form where id = ?",
                String.class, formId);
    }

    @Test
    @DisplayName("T1 本人发起: ext 权威写成本人/主动型, 客户端类别被剔除; 通过后建单类别空、说明与备注照存")
    @SuppressWarnings("unchecked")
    void selfApplyWritesAuthorityAndCreatesSlip() {
        String resp = postAs(cookie, "/api/approval/form/apply", body(Map.of(
                "employeeId", String.valueOf(emp), "leaveType", 9, "leaveReason", 19,
                "leaveReasonDesc", "个人原因", "remark", "交接完成")));
        assertThat(code(resp)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(resp, "form.id"));
        String ext = extOf(formId);
        assertThat(JsonPath.parse(ext).read("$.employeeId", String.class))
                .isEqualTo(String.valueOf(emp));
        assertThat(JsonPath.parse(ext).read("$.leaveType", Integer.class)).isEqualTo(1);
        assertThat((Map<String, Object>) JsonPath.parse(ext).read("$"))
                .doesNotContainKey("leaveReason");
        assertThat(JsonPath.parse(ext).read("$.leaveReasonDesc", String.class)).isEqualTo("个人原因");
        assertThat(JsonPath.parse(ext).read("$.remark", String.class)).isEqualTo("交接完成");

        approveToEnd(formId);
        Map<String, Object> slip = jdbc.queryForMap(
                "select leave_reason, leave_reason_desc, remark, confirm_status "
                        + "from hros_employee_leave where approval_form_id = ?", formId);
        assertThat(slip.get("leave_reason")).isNull();
        assertThat(slip.get("leave_reason_desc")).isEqualTo("个人原因");
        assertThat(slip.get("remark")).isEqualTo("交接完成");
        assertThat(slip.get("confirm_status")).isEqualTo(0);
        assertThat(workStatusOf(emp)).isEqualTo(3);
    }

    @Test
    @DisplayName("T5 手机端无 ext: 服务器定离职员工=发起人, 通过后照建单 (类别/说明/备注全空)")
    void mobileNoExtStillCreatesSlip() {
        String resp = postAs(cookie, "/api/approval/form/apply", body(null));
        assertThat(code(resp)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(resp, "form.id"));
        assertThat(JsonPath.parse(extOf(formId)).read("$.employeeId", String.class))
                .isEqualTo(String.valueOf(emp));
        approveToEnd(formId);
        Map<String, Object> slip = jdbc.queryForMap(
                "select leave_reason, leave_reason_desc, remark from hros_employee_leave "
                        + "where approval_form_id = ?", formId);
        assertThat(slip.get("leave_reason")).isNull();
        assertThat(slip.get("leave_reason_desc")).isNull();
        assertThat(slip.get("remark")).isNull();
        assertThat(workStatusOf(emp)).isEqualTo(3);
    }

    @Test
    @DisplayName("T6 驳回重提同本人闸: 新单 ext 仍权威写本人, 说明随重提更新")
    void resubmitKeepsSelfEnforcement() {
        String resp = postAs(cookie, "/api/approval/form/apply", body(Map.of(
                "leaveReasonDesc", "原说明", "remark", "交接完成")));
        assertThat(code(resp)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(resp, "form.id"));
        rejectAtFirst(formId);

        String again = postAs(cookie, "/api/approval/form/resubmit", Map.of(
                "id", String.valueOf(formId), "reason", "本人离职重提",
                "startDate", lastDay,
                "approverUserIds", List.of(String.valueOf(seedApproverId())),
                "ext", OaJsonb.write(Map.of("leaveReasonDesc", "重提说明", "remark", "交接完成"))));
        assertThat(code(again)).isEqualTo("OK");
        long newId = Long.parseLong(dataValue(again, "form.id"));
        String ext = extOf(newId);
        assertThat(JsonPath.parse(ext).read("$.employeeId", String.class))
                .isEqualTo(String.valueOf(emp));
        assertThat(JsonPath.parse(ext).read("$.leaveReasonDesc", String.class)).isEqualTo("重提说明");
    }

    @Test
    @DisplayName("T7 代发拒: ext.employeeId 填他人 → APR-1141")
    void otherEmployeeRejected() {
        String resp = postAs(cookie, "/api/approval/form/apply", body(Map.of(
                "employeeId", String.valueOf(otherEmp), "remark", "替人提交")));
        assertThat(code(resp)).isEqualTo("APR-1141");
    }

    @Test
    @DisplayName("T8 未绑档案拒: 发起账号未绑员工 → APR-1140 原句")
    void unboundAccountRejected() {
        long userId = ensureUser(UNBOUND_USER, "未绑档案账号", SMOKE_PASSWORD);
        String session = loginSession(UNBOUND_USER, SMOKE_PASSWORD);
        jdbc.update("update hros_employee set sys_user_id = null where sys_user_id = ?", userId);
        String resp = postAs(session, "/api/approval/form/apply", body(Map.of("remark", "无档案")));
        assertThat(code(resp)).isEqualTo("APR-1140");
        assertThat(resp).contains("你的账号未关联花名册档案，不能发起离职，请联系人事");
    }

    @Test
    @DisplayName("原因文字超 200 字 → APR-1143 (备注不拦 = 手机端过渡)")
    void descTooLongRejected() {
        String resp = postAs(cookie, "/api/approval/form/apply", body(Map.of(
                "leaveReasonDesc", "长".repeat(201), "remark", "交接完成")));
        assertThat(code(resp)).isEqualTo("APR-1143");
    }
}