package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import com.jc.oa.system.entity.SysUserEntity;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import java.util.HashMap;

/**
 * 自定义行条件维端到端 (条件维刀): 预设维按行推导 (绑 LEAVE 组件或池挂 leaveType → 假种维;
 * resign 同名键是离职类型不算; 金额挂金额控件开关) + 假期类型发起放行与快照改名生效 +
 * 求值读 ext.ctrls (假种分支真命中/不命中走默认) + 薄片闸 (其余组件字段仍拒)。
 * duration 维自定义行不做 (无起止时长计算, L2 计算绑定刀后置)。
 */
class ApprovalCustomCondDimFlowTest extends PersonnelFlowTestSupport {

    private static final String SAVE_PATH = "/api/approval/customtype/save";
    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String SECOND_USER = "cond_dim_appr";
    private static final String PASSWORD = "CondDim123";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    @BeforeEach
    void ensureSecondApprover() {
        if (idOfOrNull(SECOND_USER) == 0) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(SECOND_USER);
            user.setNickname("条件维审批人");
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
    }

    @Test
    @DisplayName("预设维按行推导: LEAVE 组件/池 leaveType 出假种维; resign 同名键与裸行不出; 金额挂控件")
    void customDimsFollowRowShape() {
        int leaveBound = newType(Map.of("name", "条件维-绑请假", "component", "leave",
                "controls", List.of("text")));
        int poolLeave = newType(Map.of("name", "条件维-池假种", "controls", List.of("leaveType")));
        int resignBound = newType(Map.of("name", "条件维-绑离职", "component", "resign"));
        int bareAmount = newType(Map.of("name", "条件维-裸行金额", "controls", List.of("amount")));
        int amountOff = newType(Map.of("name", "条件维-无金额", "controls", List.of("text")));

        saveDefOk(leaveBound, branchTree(selfId(), selfId()));
        saveDefOk(poolLeave, branchTree(selfId(), selfId()));
        saveDefOk(bareAmount, amountTree(selfId()));
        assertThatThrownBy(() -> saveDef(resignBound, branchTree(selfId(), selfId())))
                .as("resign 的 leaveType 键是离职类型, 不是假种供给")
                .hasMessageContaining("未提供").hasMessageContaining("假种");
        assertThatThrownBy(() -> saveDef(leaveBound, amountTree(selfId())))
                .as("LEAVE 组件不带金额字段, 金额维仍挂金额控件开关")
                .hasMessageContaining("未提供").hasMessageContaining("金额");
        assertThatThrownBy(() -> saveDef(amountOff, amountTree(selfId())))
                .hasMessageContaining("未提供");
    }

    @Test
    @DisplayName("金额维贯通 (2026-11-13): 明细含金额列供给金额维; 明细不含金额列仍拒")
    void linesAmountColumnSuppliesAmountDim() {
        int linesWithAmount = newType(Map.of("name", "条件维-明细金额", "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("name", "明细", "required", true,
                        "children", List.of(Map.of("t", "amount", "name", "金额",
                                "required", true))))));
        int linesNoAmount = newType(Map.of("name", "条件维-明细无金额", "controls", List.of("lines"),
                "meta", Map.of("lines", Map.of("name", "明细", "required", true,
                        "children", List.of(Map.of("t", "text", "name", "事项",
                                "required", false))))));

        saveDefOk(linesWithAmount, amountTree(selfId()));
        assertThatThrownBy(() -> saveDef(linesNoAmount, amountTree(selfId())))
                .as("明细不含金额列 = 金额维不供给")
                .hasMessageContaining("未提供").hasMessageContaining("金额");
    }

    @Test
    @DisplayName("假期类型发起端到端: 快照 n 随改名 / 假种分支命中 / 不命中走默认")
    void leaveTypeSubmitsAndDrivesBranches() {
        int bound = newType(Map.of("name", "条件维端到端", "component", "leave",
                "controls", List.of("text"),
                "meta", Map.of("leaveType", Map.of("name", "事由类型"))));
        long defaultApprover = adminId();
        saveDefOk(bound, branchTree(selfId(), defaultApprover));

        String hit = post(APPLY_PATH, withExt(base(bound), hitExt()));
        assertThat(code(hit)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(hit, "form.id"));
        assertThat(stepApprover(formId)).as("假种=事假 命中第一分支").isEqualTo(selfId());
        String ext = jdbc.queryForObject(
                "select ext::text from hros_approval_form where id = ?", String.class, formId);
        assertThat(ext).as("快照 n 取组件字段改名").contains("leaveType").contains("事由类型");

        String miss = post(APPLY_PATH, withExt(base(bound),
                "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"2\"},{\"k\":\"text\",\"v\":\"调休假\"}]}"));
        assertThat(code(miss)).isEqualTo("OK");
        assertThat(stepApprover(Long.parseLong(dataValue(miss, "form.id"))))
                .as("假种不命中走默认分支").isEqualTo(defaultApprover);
    }

    @Test
    @DisplayName("池挂假期类型同样驱动分支 (值同字典码)")
    void poolLeaveTypeDrivesBranches() {
        int pool = newType(Map.of("name", "池假种分支", "controls", List.of("leaveType")));
        saveDefOk(pool, branchTree(selfId(), adminId()));
        String ok = post(APPLY_PATH, withExt(base(pool),
                "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"1\"}]}"));
        assertThat(code(ok)).isEqualTo("OK");
        assertThat(stepApprover(Long.parseLong(dataValue(ok, "form.id")))).isEqualTo(selfId());
    }

    @Test
    @DisplayName("薄片闸: 组件其他字段仍拒 / resign 同名键不放行 / 未知假种拒")
    void thinSliceGates() {
        int bound = newType(Map.of("name", "薄片-绑请假", "component", "leave"));
        int resign = newType(Map.of("name", "薄片-绑离职", "component", "resign"));

        assertThat(post(APPLY_PATH, withExt(base(bound),
                "{\"ctrls\":[{\"k\":\"startDate\",\"v\":\"2026-02-01\"}]}")))
                .as("薄片只放行假期类型, 其余组件字段留发起字段控件化刀")
                .contains("不存在或未启用");
        assertThat(post(APPLY_PATH, withExt(base(resign),
                "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"1\"}]}")))
                .as("resign 同名键是离职类型, 不放行")
                .contains("不存在或未启用");
        assertThat(post(APPLY_PATH, withExt(base(bound),
                "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"99\"}]}")))
                .contains("选择的假期类型不存在");
    }

    // ──── 夹具 ────

    private int newType(Map<String, Object> payload) {
        String saved = post(SAVE_PATH, payload);
        assertThat(code(saved)).isEqualTo("OK");
        int formType = Integer.parseInt(dataValue(saved, "formType"));
        // 新码位可能复用被别类物理清掉的 V240 种子码（2121 种子定义带发起范围 initiator），
        // 残留 flow_def 会抢在控件字段闸前拒 APR-1094 —— 本类新类型一律从干净定义起步
        jdbc.update("delete from hros_approval_flow_def where form_type = ?", formType);
        return formType;
    }

    private void saveDefOk(int formType, String tree) {
        flowDefWriteService.save(saveReq(formType, tree));
    }

    private ApprovalFlowDefEntity saveDef(int formType, String tree) {
        return flowDefWriteService.save(saveReq(formType, tree));
    }

    private ApprovalFlowDefSaveRequest saveReq(int formType, String tree) {
        return new ApprovalFlowDefSaveRequest(formType, "条件维冒烟", tree,
                null, null, true);
    }

    /** 单分支假种树: 假种含 1(事假) → 指定审批人; 默认列指另一人 */
    private String branchTree(long hitApprover, long defaultApprover) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"事假","priority":1,
                "conditions":[{"dim":"leaveType","values":["1"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(hitApprover, defaultApprover);
    }

    /** 金额分支树 (≥9999 不可达, 仅验预设闸形状) */
    private String amountTree(long approverId) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"大额","priority":1,
                "conditions":[{"dim":"amount","op":2,"value":9999}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(approverId, approverId);
    }

    /** 假种=事假 + 通用文本控件的双控件载荷 */
    private String hitExt() {
        return "{\"ctrls\":[{\"k\":\"leaveType\",\"v\":\"1\"},{\"k\":\"text\",\"v\":\"外勤事由\"}]}";
    }

    /** 基础发起载荷 (自审链绕无路由 APR-1072; 有定义时定义树胜出) */
    private Map<String, Object> base(int formType) {
        return Map.of(
                "formType", formType,
                "approverUserIds", List.of(selfId()),
                "reason", "条件维冒烟",
                "startDate", "2026-02-01");
    }

    private Map<String, Object> withExt(Map<String, Object> base, String ext) {
        Map<String, Object> body = new HashMap<>(base);
        body.put("ext", ext);
        return body;
    }

    private Long stepApprover(long formId) {
        return jdbc.queryForObject(
                "select approver_user_id from hros_approval_step where form_id = ? and node_kind = 1",
                Long.class, formId);
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }

    private long adminId() {
        return idOfOrNull(SECOND_USER);
    }

    /** 用户 id (不存在折 0, 建号用例用) */
    private long idOfOrNull(String username) {
        return idOf("select coalesce((select id from sys_user where username = '"
                + username + "'), 0)");
    }
}
