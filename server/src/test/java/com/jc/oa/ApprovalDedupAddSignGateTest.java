package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.enums.ApprovalStatusEnum;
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
 * 审批缺陷修复回归 (2026-10-30 全链测试 API 手测定性 → 集成钉死):
 * ① dedup=2 自动通过死单 —— nextApproverSeq 只认未处理行, 批完正常节点后剩余全自动
 *    通过 = 直达终局, 不再停在自动通过行等一个无人能批的动作 (APR-1030 永拒死单);
 * ② 选人闸挡停用 —— 停用账号选入审批人/抄送拒 APR-1011/1081 (停用号不能登录, 入链即死档),
 *    已入链单展示不受影响 (拼名走全量未删行)。
 */
class ApprovalDedupAddSignGateTest extends PersonnelFlowTestSupport {

    private static final String APPLY_PATH = "/api/approval/form/apply";
    private static final String APPROVE_PATH = "/api/approval/form/approve";
    private static final String DISABLED_USER = "dedup_gate_disabled";
    private static final String PASSWORD = "DedupGate123";

    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;

    @BeforeEach
    void ensureApprovers() {
        ensureUser(DISABLED_USER, "去重闸停用号");
    }

    @AfterEach
    void clean() {
        jdbc.update("delete from hros_approval_step where form_id in "
                + "(select id from hros_approval_form where form_type >= 2000)");
        jdbc.update("delete from hros_approval_form where form_type >= 2000");
        jdbc.update("delete from hros_approval_flow_def where form_type >= 2000");
        jdbc.update("delete from hros_approval_custom_type where form_type >= 2000");
        jdbc.update("update sys_user set status = 0 where username = ?", DISABLED_USER);
    }

    @Test
    @DisplayName("dedup=2 自动通过死单修复: 批完正常节点剩余全自动通过 → 直达终局已通过")
    void dedupAutoPassReachesFinal() {
        long self = selfId();
        int ft = newType("去重死单回归");
        saveDef(ft, 2, twoNodeTree(self));

        String applied = post(APPLY_PATH, base(ft));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        Integer passSeq = jdbc.queryForObject(
                "select seq from hros_approval_step where form_id = ? and action = 2", Integer.class,
                formId);
        assertThat(passSeq).as("重复行物化即自动通过").isEqualTo(2);
        assertThat(jdbc.queryForObject(
                "select comment from hros_approval_step where form_id = ? and seq = 2",
                String.class, formId)).contains("自动通过");

        String approved = post(APPROVE_PATH, Map.of("id", String.valueOf(formId)));
        assertThat(code(approved)).as("修复前: 停在自动通过行, APR-1030 永拒死单")
                .isEqualTo("OK");
        assertThat(jdbc.queryForObject(
                "select status from hros_approval_form where id = ?", Integer.class, formId))
                .as("剩余全自动通过 = 直达终局, 不留死单")
                .isEqualTo(ApprovalStatusEnum.APPROVED.code());
    }

    @Test
    @DisplayName("选人闸挡停用: 停用账号选入审批人/抄送均拒 APR-1011, 已入链单展示不受影响")
    void suspendedUserRejectedAtLaunch() {
        long disabled = idOf("select id from sys_user where username = '" + DISABLED_USER + "'");
        int ft = newType("停用闸回归");
        assertThat(code(post(APPLY_PATH, base(ft, List.of(String.valueOf(disabled))))))
                .as("启用账号正常发起").isEqualTo("OK");
        jdbc.update("update sys_user set status = 1 where id = ?", disabled);

        String asApprover = post(APPLY_PATH, base(ft, List.of(String.valueOf(disabled))));
        assertThat(code(asApprover)).isEqualTo("APR-1011");
        assertThat(asApprover).contains("不可用");
        Map<String, Object> withCc = new HashMap<>(
                base(ft, List.of(String.valueOf(selfId()))));
        withCc.put("ccUserIds", List.of(String.valueOf(disabled)));
        assertThat(code(post(APPLY_PATH, withCc)))
                .as("抄送位同走选人闸 (发起侧 cc 解析复用 resolveApprovers, 码面同 APR-1011)")
                .isEqualTo("APR-1011");

        long inChainForm = jdbc.queryForObject(
                "select id from hros_approval_form where form_type = ? "
                        + "order by id desc limit 1", Long.class, ft);
        assertThat(code(get("/api/approval/detail?id=" + inChainForm)))
                .as("停用不撕已入链单: 详情拼名走全量未删行").isEqualTo("OK");
    }

    // ──── 夹具 ────

    private void ensureUser(String username, String nickname) {
        if (idOf("select coalesce((select id from sys_user where username = '"
                + username + "'), 0)") == 0) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(username);
            user.setNickname(nickname);
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
    }

    private int newType(String name) {
        String saved = post("/api/approval/customtype/save",
                Map.of("name", name, "controls", List.of("text")));
        assertThat(code(saved)).isEqualTo("OK");
        return Integer.parseInt(dataValue(saved, "formType"));
    }

    private void saveDef(int formType, Integer dedupMode, String tree) {
        flowDefWriteService.save(new ApprovalFlowDefSaveRequest(formType,
                "闸修复回归", tree, dedupMode, null, true));
    }

    /** 同人两审批节点 (dedup=2 时第二节点整列自动通过) */
    private String twoNodeTree(long approver) {
        return """
            [{"kind":"approver","mode":"sequence","source":"members","userIds":["%d"]},
             {"kind":"approver","mode":"sequence","source":"members","userIds":["%d"]}]
            """.formatted(approver, approver);
    }

    /** 基础发起载荷 (自审链绕无路由 APR-1072; 有定义时定义树胜出) */
    private Map<String, Object> base(int formType) {
        return base(formType, List.of(String.valueOf(selfId())));
    }

    private Map<String, Object> base(int formType, List<String> approverUserIds) {
        return Map.of(
                "formType", formType,
                "approverUserIds", approverUserIds,
                "reason", "闸修复回归",
                "startDate", "2026-02-01");
    }

    private long selfId() {
        return idOf("select id from sys_user where username = '" + SMOKE_USER + "'");
    }
}
