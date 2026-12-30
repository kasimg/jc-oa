package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U09 · 报销链的「实际审批人（审批账号）」读侧面 (甲方 0924-2#4「所有节点增加展示实际的审批人
 * （审批账号）而不仅仅是角色」，用户 2026-09-29 明确扩围到所有审批流程的所有节点)。
 *
 * <p>口径与 U08 结算域完全一致：<b>账号不另存一列</b> —— {@code reim_log.created_by} 从 V18 起就在库里，
 * 由 OaMetaObjectHandler 从会话填、写入方 (引擎回写 handler / AP 打款) 禁前端传，读侧反查成
 * {@code sys_user.username} 随 {@code logs[].acct} 下发，零 migration、零新真相。写侧落库
 * (created_by 真填进引擎链留痕) 钉在 {@link ReimEngineMigrationFlowTest} RE02。</p>
 *
 * <p>本类收读侧三态与形状：① 历史/演示档没有 created_by → acct 出空串，前端显「—」，不回填不猜人；
 * ② 账号被删 → 同样空串；账号停用 → 照旧下发（当年就是他批的，把人和停用一起抹掉就不是留痕）；
 * ③ logs[] 的 at/who/acct/what 四键与时间正序口径 (A8)。</p>
 *
 * <p>纪律: 涉权限/账号链的 U 行验收固定真库链，mock 轨恒放行不参与验收 —— 本类只是后端侧的机械回归。</p>
 */
public class ReimApproverAccountU09Test extends ReimTestSupport {

    private static final String GONE_USER = "u09_gone";
    private static final String DISABLED_USER = "u09_disabled";

    /** 直插一条留痕并显式给 created_by (夹具走的 JDBC 不经 MP 填充器，正是要钉的两轨) */
    private void insertLogWithCreator(long reimId, String action, String detail, String who,
            Long createdBy, String at) {
        jdbc.update("""
                insert into reim_log (reim_id, action, detail, operator_name, created_by, created_at)
                values (?, ?, ?, ?, ?, ?::timestamptz)
                """, reimId, action, detail, who, createdBy, at);
    }

    private long userIdOf(String username) {
        Long id = jdbc.queryForObject("select id from sys_user where username = ? limit 1",
                Long.class, username);
        assertThat(id).as("夹具账号 %s 没建上", username).isNotNull();
        return id;
    }

    private void insertUser(String username, String nickname, int status, boolean deleted) {
        jdbc.update("""
                insert into sys_user (username, nickname, password, user_type, status, deleted)
                values (?, ?, 'x', 0, ?, ?)
                on conflict do nothing
                """, username, nickname, status, deleted);
    }

    @SuppressWarnings("unchecked")
    private List<Map<String, Object>> logs(String code) {
        return (List<Map<String, Object>>) reimRow(code).get("logs");
    }

    // ---------------------------------------------------------------- ① 说不出就空着

    @Test
    @DisplayName("历史/演示档没有 created_by → acct 出空串，前端显「—」，不回填不猜人")
    void legacyLogWithoutCreatedByHasNoAccount() {
        long id = insertReim(902, "BXMU09LEGACY", 0);
        insertReimLog(id, "FINANCE", "财务审批通过 · 打款备注=费用报销", "周敏", "2026-09-19 10:20:41");
        Map<String, Object> only = logs("BXMU09LEGACY").get(0);
        assertThat(only).containsEntry("who", "周敏").containsEntry("acct", "");
    }

    @Test
    @DisplayName("账号后来被删除 → 同样空串，不许把留痕挂到别的账号上")
    void deletedAccountYieldsNoAccount() {
        insertUser(GONE_USER, "已删的人", 0, false);
        long goneId = userIdOf(GONE_USER);
        long id = insertReim(903, "BXMU09GONE", 0);
        insertLogWithCreator(id, "GM", "总经办审批通过，生成付款待办", "已删的人", goneId,
                "2026-09-20 10:00:00");
        jdbc.update("delete from sys_user_role where user_id = ?", goneId);
        jdbc.update("delete from sys_user where id = ?", goneId);
        assertThat(logs("BXMU09GONE").get(0)).containsEntry("who", "已删的人").containsEntry("acct", "");
    }

    @Test
    @DisplayName("账号只是被停用 → 账号照旧下发：当年就是他批的，把人和停用一起抹掉就不是留痕")
    void disabledAccountStillResolves() {
        insertUser(DISABLED_USER, "停用的人", 1, false);
        long id = insertReim(904, "BXMU09DISABLED", 0);
        insertLogWithCreator(id, "FINANCE", "财务审批通过 · 打款备注=费用报销", "停用的人",
                userIdOf(DISABLED_USER), "2026-09-20 11:00:00");
        assertThat(logs("BXMU09DISABLED").get(0)).containsEntry("acct", DISABLED_USER);
    }

    // ---------------------------------------------------------------- ② 读侧搬迁不破既有键

    @Test
    @DisplayName("留痕多带一个键之后，logs[] 原有 at/who/what 三键与正序口径照旧")
    void existingLogKeysAndOrderUnchanged() {
        long id = insertReim(905, "BXMU09SHAPE", 4, 2, SMOKE_NAME, "双驳回档", null, null, null, 2);
        insertReimLog(id, "APPLY", "发起报销申请", SMOKE_NAME, "2026-09-14 15:30:00");
        insertReimLog(id, "REJECT", "驳回 · 第一意见", "周敏", "2026-09-15 09:42:10");
        List<Map<String, Object>> steps = logs("BXMU09SHAPE");
        assertThat(steps).hasSize(2);
        assertThat(steps.get(0)).containsKeys("at", "who", "acct", "what");
        assertThat(steps).extracting(s -> (String) s.get("at"))
                .isSortedAccordingTo(String::compareTo);
    }
}
