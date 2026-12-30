package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.jayway.jsonpath.JsonPath;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.hros.approval.dto.ApprovalFlowDefSaveRequest;
import com.jc.oa.hros.approval.entity.ApprovalFlowDefEntity;
import com.jc.oa.hros.approval.mapper.ApprovalFlowDefMapper;
import com.jc.oa.hros.approval.service.ApprovalFlowDefWriteService;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import java.util.List;
import java.util.Map;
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
 * 流程模板端到端 (V163/V164 定义树, V172 模板刀, 刀2 变体与发起范围双退役, 审批发起
 * 单源化刀拆准入): 默认流程保存 → 发起按树建链 (flow_def_id 留痕, defaultNodes 命中) +
 * 发起人条件只做路由分流 (命中走分支链, 未中走默认链, 不再拒发起 —— APR-1094 退役) +
 * 维度预设闸 (树内条件 ∈ 预设集) + 类型行发起停发闸 (apply_hidden → APR-1134)。
 * 存量 2121 迁移语义见 ApprovalInitiatorMigrationFlowTest; 回退链 (无定义走 route/自选链)
 * 由 ApprovalFormFlowTest / ApprovalDeptLeaderFlowTest 覆盖。
 */
class ApprovalFlowDefFlowTest extends PersonnelFlowTestSupport {

    private static final String APPLICANT_USER = "flow_def_appl";
    private static final String APPROVER_USER = "flow_def_appr";
    private static final String PASSWORD = "FlowDef123";

    @Autowired
    private SysUserMapper sysUserMapper;
    @Autowired
    private ApprovalFlowDefWriteService flowDefWriteService;
    @Autowired
    private ApprovalFlowDefMapper flowDefMapper;

    private long applicantId;
    private long approverId;

    @BeforeEach
    void establishUsers() {
        applicantId = ensureUser(APPLICANT_USER, "定义树申请人");
        approverId = ensureUser(APPROVER_USER, "定义树审批人");
    }

    @AfterEach
    void cleanDefs() {
        // 定义测试的 def 残留会改同库其它公出发起的落链 (定义优先于路由/自选链), 用后即清
        jdbc.update("delete from hros_approval_flow_def where form_type = 10");
    }

    @Test
    @DisplayName("定义树发起: 不可达分支条件 → defaultNodes 建链 + flow_def_id 留痕")
    void defTreeBuildsChainAndLeavesTrace() {
        saveDef(flowTree(approverId));

        String applied = postAs(loginAs(APPLICANT_USER), "/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(),
                "reason", "定义树冒烟公出",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(3))));
        assertThat(code(applied)).isEqualTo("OK");
        long formId = Long.parseLong(dataValue(applied, "form.id"));

        Long assignee = jdbc.queryForObject(
                "select approver_user_id from hros_approval_step where form_id = ? and node_kind = 1",
                Long.class, formId);
        assertThat(assignee).isEqualTo(approverId);
        Long defId = jdbc.queryForObject(
                "select flow_def_id from hros_approval_form where id = ?", Long.class, formId);
        assertThat(defId).isNotNull();
    }

    @Test
    @DisplayName("发起人条件只路由 (发起单源化刀): 成员条件外走默认链 OK, 命中走分支链 OK")
    void initiatorConditionRoutesOnly() {
        saveDef(initiatorMemberTree(approverId, approverId));

        // 条件未中: 不拦发起 (原 APR-1094 退役), 走默认链
        String outside = postAs(loginAs(APPLICANT_USER), "/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(),
                "reason", "条件外冒烟",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(3))));
        assertThat(code(outside)).as("条件外不拒发起").isEqualTo("OK");
        assertThat(stepNodeKind1(outside)).as("默认链单审批节点").isEqualTo(1);

        // 条件命中: 走分支链 (节点数同构, 差异在落点 —— 分支/默认落点分流由
        // ApprovalInitiatorScopeFlowTest IS02/IS03 用不同审批人钉住)
        String inside = postAs(loginAs(APPROVER_USER), "/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(),
                "reason", "条件内冒烟",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(4))));
        assertThat(code(inside)).as("条件内不拒发起").isEqualTo("OK");
        assertThat(stepNodeKind1(inside)).as("分支链单审批节点").isEqualTo(1);
    }

    @Test
    @DisplayName("flowdef 读口 (发起单源化刀): rows.def 不再下发 canApply (发起全员不读树)")
    void flowDefViewHasNoCanApply() {
        saveDef(flowTree(approverId));
        String body = get("/api/approval/flowdef?formType=10");
        assertThat(code(body)).isEqualTo("OK");
        Map<String, Object> def = JsonPath.parse(body).read("$.data.rows.def", Map.class);
        assertThat(def).containsKeys("formType", "tree", "enabled")
                .doesNotContainKey("canApply");
    }

    /** 链上审批节点数 (node_kind=1) */
    private int stepNodeKind1(String applied) {
        long formId = Long.parseLong(dataValue(applied, "form.id"));
        Integer n = jdbc.queryForObject("select count(*) from hros_approval_step "
                + "where form_id = ? and node_kind = 1", Integer.class, formId);
        return n == null ? 0 : n;
    }

    @Test
    @DisplayName("维度预设闸 (条件维刀退役开关): 树内条件 ∈ 预设集直过; 越预设人话拒")
    void condDimsGates() {
        // 公出预设 = 部门+时长: 时长条件直接过 (开关机制退役, 不再有「未启用」闸)
        saveDef(flowTree(approverId));
        // 假种 ∉ 公出预设 = 拒, 文案指回条件行 (不自动清理树上条件)
        assertThatThrownBy(() -> saveDef(leaveTypeTree(approverId)))
                .isInstanceOf(Exception.class)
                .hasMessageContaining("未提供")
                .hasMessageContaining("删除");
    }

    @Test
    @DisplayName("数值维空值保存闸 (刀3 金额 null 根治): 缺比较值 APR-1132 人话拒")
    void numericCondValueGate() {
        assertThatThrownBy(() -> saveDef(durationNoValueTree(approverId)))
                .isInstanceOf(Exception.class)
                .hasMessageContaining("条件维度 时长(小时)")
                .hasMessageContaining("须提供比较值");
    }

    /** 公出定义树: 超长时长分支 (不可达) + 默认分支指 approverId */
    private String flowTree(long approverId) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"超长公出","priority":1,
                "conditions":[{"dim":"duration","op":2,"value":9999}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(approverId, approverId);
    }

    /** 发起人成员型条件树 (刀2 发起范围重构: 准入由树内 initiator 条件承载) */
    private String initiatorMemberTree(long allowedUserId, long approverId) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"指定发起人","priority":1,
                "conditions":[{"dim":"initiator","initiatorKind":3,"values":["%d"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(allowedUserId, approverId, approverId);
    }

    /** 时长缺比较值树 (数值维空值闸用; duration ∈ 公出预设, 隔离「维度预设」干扰) */
    private String durationNoValueTree(long approverId) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"超长公出","priority":1,
                "conditions":[{"dim":"duration","op":2}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(approverId, approverId);
    }

    /** 假种条件树 (公出型越预设用) */
    private String leaveTypeTree(long approverId) {
        return """
            [{"kind":"branch",
              "branches":[{"name":"事假公出","priority":1,
                "conditions":[{"dim":"leaveType","values":["1"]}],
                "nodes":[{"kind":"approver","mode":"any","source":"members",
                  "userIds":["%d"]}]}],
              "defaultNodes":[{"kind":"approver","mode":"any","source":"members",
                "userIds":["%d"]}]}]
            """.formatted(approverId, approverId);
    }

    /** 模板保存 (直调服务口, 端点权限面由 web 刀落): 每型恰一默认行按型 upsert */
    private ApprovalFlowDefEntity saveDef(String tree) {
        ApprovalFlowDefEntity saved = flowDefWriteService.save(new ApprovalFlowDefSaveRequest(
                10, "定义树冒烟-公出", tree, null, null, true));
        ApprovalFlowDefEntity reloaded = flowDefMapper.selectOne(Wrappers.<ApprovalFlowDefEntity>lambdaQuery()
                .eq(ApprovalFlowDefEntity::getId, saved.getId()));
        assertThat(reloaded).isNotNull();
        return saved;
    }

    private long ensureUser(String username, String nickname) {
        SysUserEntity existing = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, username).last(OaConstants.SQL_LIMIT_ONE));
        if (existing == null) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(username);
            user.setUserType(0);
            user.setStatus(0);
            user.setNickname(nickname);
            user.setPassword(passwordEncoder.encode(PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
        return idOf("select id from sys_user where username = '" + username + "'");
    }

    private String loginAs(String username) {
        grantAdminRole(username);
        return loginSession(username, PASSWORD);
    }

    private String postAs(String sessionCookie, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }
}
