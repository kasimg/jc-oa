package com.jc.oa;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTime;
import com.jc.oa.system.entity.SysUserEntity;
import com.jc.oa.system.mapper.SysUserMapper;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 审批解耦刀 (2026-10-29) 集成测试: 零功能点账号全链走通 —— 用户拍板「审批流与权限系统
 * 解耦, 指派即授权」: 发起全员 (审批发起单源化刀起, 原范围闸 APR-1094 已退役; 只剩类型行
 * apply_hidden 停发闸 APR-1134), 动作由节点指派 APR-1030 判, 老点闸
 * approval.form.apply/review 退役 (无任何角色/点的普通员工发起与审批不再 AUTH-403)。
 * 同时钉两笔: ①终局跨过抄送通知 —— 审批人后面挂抄送、一步到终局时也要发「抄送 ·」站内信
 * (槽 1 实测逮住的洞: 原实现只算到下一审批节点之间); ②对照组 —— 非当前审批人 (同样零点)
 * 仍被 APR-1030 拒, 解耦不等于裸奔。
 */
@Tag("data-safety")
class ApprovalAssignedAuthFlowTest extends PersonnelFlowTestSupport {

    private static final String APPLICANT_USER = "assign_auth_appl";
    private static final String APPROVER_USER = "assign_auth_appr";
    private static final String CC_USER = "assign_auth_cc";
    private static final String PLAIN_PASSWORD = "AssignAuth123";

    @Autowired
    private SysUserMapper sysUserMapper;

    private String applicantCookie;
    private String approverCookie;
    private String ccCookie;
    private long approverId;
    private long ccUserId;

    @BeforeEach
    void establishPlainUsers() {
        ensurePlainUser(APPLICANT_USER, "指派发起人");
        approverId = ensurePlainUser(APPROVER_USER, "指派审批人");
        ccUserId = ensurePlainUser(CC_USER, "指派抄送人");
        // 关键: 不挂任何角色/功能点 (对照组语义) —— 老实现这里发起/审批都会 AUTH-403
        applicantCookie = plainLogin(APPLICANT_USER);
        approverCookie = plainLogin(APPROVER_USER);
        ccCookie = plainLogin(CC_USER);
        // 密闭夹具: 本测试钉「无定义无路由自选链兜底」路径。每 JVM 临时库里同 fork 的兄弟类
        // 会给 formType 10 落流程定义/路由且不回滚 —— 定义清掉后 apply 会回退路由解析,
        // 路由不清照样撞树/路由成员解析 (APR-1079), 两张表一起清
        jdbc.update("delete from hros_approval_flow_def where form_type = 10");
        jdbc.update("delete from hros_approval_route where form_type = 10");
    }

    /** 建零角色账号 (存在即复用); 刻意不调 grantAdminRole —— 本测试钉的就是无点可用 */
    private long ensurePlainUser(String username, String nickname) {
        SysUserEntity existing = sysUserMapper.selectOne(Wrappers.<SysUserEntity>lambdaQuery()
                .eq(SysUserEntity::getUsername, username).last(OaConstants.SQL_LIMIT_ONE));
        if (existing == null) {
            SysUserEntity user = new SysUserEntity();
            user.setUsername(username);
            user.setNickname(nickname);
            user.setUserType(0);
            user.setStatus(0);
            user.setPassword(passwordEncoder.encode(PLAIN_PASSWORD));
            user.setMustChangePassword(false);
            sysUserMapper.insert(user);
        }
        return idOf("select id from sys_user where username = '" + username + "'");
    }

    private String plainLogin(String username) {
        return loginSession(username, PLAIN_PASSWORD);
    }

    private String postAs(String sessionCookie, String path, Object body) {
        HttpHeaders headers = new HttpHeaders();
        headers.set(HttpHeaders.COOKIE, sessionCookie);
        ResponseEntity<String> resp = rest.exchange(path, HttpMethod.POST,
                new HttpEntity<>(body, headers), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    /** 公出发起 (无定义型自选链兜底), 链 = 审批人 + 抄送人挂审批人后面, 回新单 id */
    private long applyWithCc(String sessionCookie) {
        String applied = postAs(sessionCookie, "/api/approval/form/apply", Map.of(
                "formType", 10,
                "approverUserIds", List.of(String.valueOf(approverId)),
                "ccUserIds", List.of(String.valueOf(ccUserId)),
                "reason", "解耦刀冒烟公出一天",
                "startDate", OaTime.DATE.format(OaTime.today().plusDays(3))));
        assertThat(code(applied)).isEqualTo("OK");
        return Long.parseLong(dataValue(applied, "form.id"));
    }

    @Test
    @DisplayName("零点全链: 无点发起 OK / 指派审批人无点同意 OK / 终局发抄送通知")
    void plainUsersRunFullChainAndTerminalCcNotified() {
        long formId = applyWithCc(applicantCookie);

        // 指派审批人 (零点) 同意 —— 老点闸这里是 AUTH-403; 终局后 status 2
        String approved = postAs(approverCookie, "/api/approval/form/approve",
                Map.of("id", String.valueOf(formId)));
        assertThat(code(approved)).isEqualTo("OK");
        assertThat(number(approved, "form.status")).isEqualTo(2);

        // 终局跨过抄送: 抄送人收到「抄送 ·」站内信 (修复前直达终局整段跳过)
        Integer ccMsgs = jdbc.queryForObject(
                "select count(*) from sys_message where receiver_id = ? and title like '抄送 ·%'",
                Integer.class, ccUserId);
        assertThat(ccMsgs).isEqualTo(1);
    }

    @Test
    @DisplayName("业务闸仍在: 同为零点的非当前审批人同意被 APR-1030 拒")
    void plainNonAssigneeStillRejectedByBusinessGate() {
        long formId = applyWithCc(applicantCookie);

        // 抄送人也是零点, 但不是当前节点指派审批人 —— 业务闸原句上屏 (不是 AUTH-403)
        assertThat(code(postAs(ccCookie, "/api/approval/form/approve",
                Map.of("id", String.valueOf(formId))))).isEqualTo("APR-1030");
    }
}
