package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * U08 · 结算域两链的「实际审批人（审批账号）」(甲方 0924-2#4「所有节点增加展示实际的审批人
 * （审批账号）而不仅仅是角色」)。
 *
 * <p>账号<b>不另存一列</b> —— 留痕行的 {@code created_by} 本来就是「哪个会话主体写的这一行」
 * (OaMetaObjectHandler 从 OperatorHolder 填、禁前端传，批 1 之后一直没读者)，本类钉的就是把它
 * 反查成 {@code sys_user.username} 随读侧一起下发：申请链 {@code steps[].acct}、
 * 结算单链 {@code logs[].acct} 与 {@code genAcct}。于是零 migration、零新真相。</p>
 *
 * <p>三条容易写歪的地方各钉一例：① <b>账号只认会话</b> —— 门户那一关的 {@code who} 是业务字段
 * (供应商 main 联系人，契约 A4 例外)，显示名照它落、账号仍是点按钮的那个人，绝不能拿自报的 who
 * 当账号（那正是「角色换成一个可以编的名字」）；② <b>没有账号就空着</b> —— 历史行 created_by 为空、
 * 账号已删，两种都出 {@code ""} 由前端显「—」，不回填不猜（演示 seed 的 created_by 已在
 * db/seed/settle.sql 一并清成 NULL，理由写在那儿）；③ 结算单键上 {@code acct} 早被「收款账号快照」
 * 占了，生成人的登录名只能另起 {@code genAcct}，一例把这条碰撞钉住。</p>
 *
 * <p>纪律: 涉权限的 U 行验收固定真库链，mock 轨恒放行不参与验收 —— 本类只是后端侧的机械回归。</p>
 */
public class SettleApproverAccountU08Test extends SettleTestSupport {

    private static final String CONTACT = "张三";
    private static final String DELETED_USER = "u08_gone";

    private long projectId;
    private long supId;

    @BeforeEach
    void seedStubArchive() {
        supId = insertSup(9108, "账号测供应商", CONTACT, "4402****9108");
        projectId = insertProject(9108, "PRJ-U08", "账号测项目");
    }

    // ---------------------------------------------------------------- ① 账号只认会话

    @Test
    @DisplayName("商务审批通过 → steps[].acct 就是那个登录账号，显示名是它的昵称")
    @SuppressWarnings("unchecked")
    void passRecordsTheSessionAccountNotJustTheRole() {
        bizOwner(SMOKE_NAME);
        String id = applyAt(9308, "SA-2609-U81", 1);
        assertThat(code(post("/api/settle/pass", Map.of("id", id)))).isEqualTo("OK");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow(id).get("steps");
        assertThat(steps).hasSize(1);
        assertThat(steps.get(0)).containsEntry("node", "商务审批")
                .containsEntry("who", SMOKE_NAME)
                .containsEntry("acct", SMOKE_USER);
    }

    @Test
    @DisplayName("门户那一关自报 who=对接人 → 显示名照它落，账号仍是点按钮的那个人 (不许借别人的账号)")
    @SuppressWarnings("unchecked")
    void selfReportedWhoCannotBorrowAnAccount() {
        String id = applyAt(9308, "SA-2609-U82", 2);
        assertThat(code(post("/api/settle/pass", Map.of("id", id, "who", CONTACT)))).isEqualTo("OK");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow(id).get("steps");
        assertThat(steps.get(0)).containsEntry("who", CONTACT)
                .as("账号取会话主体：自报的字串换不来别人的登录名").containsEntry("acct", SMOKE_USER);
    }

    // ---------------------------------------------------------------- ② 没账号就空着

    @Test
    @DisplayName("历史行没有 created_by → acct 出空串 (前端显「—」，不回填不猜)")
    @SuppressWarnings("unchecked")
    void legacyStepWithoutCreatedByHasNoAccount() {
        String id = applyAt(9308, "SA-2609-U83", 1);
        insertStep(9308, "PM 提交", 1, "沈枭雄", "9 月量", "2026-09-08 09:00:00");
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow(id).get("steps");
        assertThat(steps.get(0)).containsEntry("who", "沈枭雄").containsEntry("acct", "");
    }

    @Test
    @DisplayName("账号后来被删除 → 同样出空串，不许把留痕挂到别的账号上")
    @SuppressWarnings("unchecked")
    void deletedAccountYieldsNoAccount() {
        String id = applyAt(9308, "SA-2609-U84", 1);
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username = ?)", DELETED_USER);
        jdbc.update("delete from sys_user where username = ?", DELETED_USER);
        jdbc.update("insert into sys_user (username, nickname, password, user_type, status, deleted) "
                + "values (?, '已删的人', 'x', 0, 1, true)", DELETED_USER);
        Long goneId = jdbc.queryForObject("select id from sys_user where username = ?",
                Long.class, DELETED_USER);
        jdbc.update("insert into settle_apply_step (apply_id, version, node, action, operator_name, "
                + "created_by, created_at) values (?, 1, '商务审批', 2, '已删的人', ?, now())",
                9308L, goneId);
        List<Map<String, Object>> steps = (List<Map<String, Object>>) applyRow(id).get("steps");
        assertThat(steps.get(0)).containsEntry("acct", "");
    }

    // ---------------------------------------------------------------- ③ 结算单链

    @Test
    @DisplayName("结算单留痕 logs[].acct + 生成人 genAcct 同套路; 键上 acct 仍是收款账号快照 (碰撞钉住)")
    @SuppressWarnings("unchecked")
    void billLogsAndGeneratedByCarryTheAccount() {
        long billId = insertBill(9309, "SB-2609-U08", 9108, "账号测供应商", "2026-09",
                "100", "100", "0", 2, "2026-09-20", "E2-4");
        insertBillLog(billId, "上传材料并确认", CONTACT, "盖章件 1 份", "2026-09-20 10:00:00");
        jdbc.update("update settle_bill_log set created_by = ? where bill_id = ?", smokeUserId, billId);
        jdbc.update("update settle_bill set generated_by = ? where id = ?", smokeUserId, billId);
        Map<String, Object> row = billRow("SB-2609-U08");
        List<Map<String, Object>> logs = (List<Map<String, Object>>) row.get("logs");
        assertThat(logs.get(0)).containsEntry("who", CONTACT).containsEntry("acct", SMOKE_USER);
        assertThat(row).containsEntry("genBy", "张云").containsEntry("genAcct", SMOKE_USER)
                .as("V15 起账单键 acct 这一格是收款账号快照，审批账号只能叫 genAcct")
                .containsEntry("acct", "4402****9108");
    }

    @Test
    @DisplayName("结算单还没有生成人 (许可开的头) → genAcct 出空串，不许回落成留痕里随便一个人")
    void billWithoutGeneratedByHasNoAccount() {
        long billId = insertBill(9310, "SB-2609-U09", 9108, "账号测供应商", "2026-09",
                "100", "100", "0", 0, null, null);
        insertBillLog(billId, "生成结算单", "系统", "聚合 1 张", "2026-09-21 10:00:00");
        assertThat(billRow("SB-2609-U09")).containsEntry("genAcct", "");
    }

    // ---------------------------------------------------------------- ④ 顺带钉住读侧搬迁

    @Test
    @DisplayName("项目 code 索引搬进 SettleLookupService 之后 proj 列照旧反查得出来")
    void projectCodeIndexStillResolves() {
        String id = applyAt(9308, "SA-2609-U85", 0);
        assertThat(applyRow(id)).containsEntry("proj", "PRJ-U08");
    }

    // ---------------------------------------------------------------- 夹具

    /** 项目的商务负责人单值兼容格 (U07 那道闸读数组∪单值) */
    private void bizOwner(String name) {
        jdbc.update("update prj_project set biz_owners = ?::jsonb, biz_owner = ? where id = ?",
                "[\"" + name + "\"]", name, projectId);
    }

    /** 直插一张停在指定态的申请 */
    private String applyAt(long id, String code, int status) {
        insertApply(id, code, supId, "账号测供应商", projectId, "2026-09", status, 1, "镇江嘉创", 3, "100");
        insertLine(id, "内容审核", "条", "100", "1", "100", "0");
        return code;
    }
}
