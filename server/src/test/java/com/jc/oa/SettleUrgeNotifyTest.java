package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算催办真发站内信 (2026-11-07, V226): 被催项目负责人收到一条站内信、留痕照写、别人收不到;
 * 正文只由服务端组装 —— preview 与实发同一组装函数, 实发再拿弹窗带回的预览原文逐字对账。
 * 真 HTTP + 真 PG, 断言落库行 (sys_message / settle_urge_log) 而不是调用次数。
 */
public class SettleUrgeNotifyTest extends SettleTestSupport {

    private static final String URGE = "settle_urge";
    private static final String PM_NAME = "催办负责人";
    private static final String MONTH = "2026-12";
    private static final String NOTE = "这个月务必结完";
    private static final String TITLE = "结算申请催办：2026-12";
    private static final String BODY = SMOKE_NAME + " 催你尽快完成 2026-12 的结算申请：还有 2 张未完成（催办供应商甲、催办供应商乙）。" + NOTE;

    private long pmUser;

    @BeforeEach
    void cleanUrgeMessages() {
        jdbc.update("delete from sys_message_status where message_id in "
                + "(select id from sys_message where msg_type = '" + URGE + "')");
        jdbc.update("delete from sys_message where msg_type = '" + URGE + "'");
        // 同 JVM 里模板编辑用例可能改过正文, 回到 default_*, 断言不随执行顺序漂
        jdbc.update("update sys_msg_template set title_tpl = default_title, content_tpl = default_content "
                + "where msg_type = '" + URGE + "'");
        pmUser = ensureUser("urge_pm", PM_NAME, SMOKE_PASSWORD);
        ensureUser("urge_bystander", "催办旁观账号", SMOKE_PASSWORD);
        ensureUser("urge_admin", "催办旁观管理员", SMOKE_PASSWORD);
        grantAdminRole("urge_admin");
    }

    /** 被催人 2026-12 两张未完成 (待商务/待财务) + 一张已结算 + 一张别月 —— 只有前两张算数 */
    private void seedUndone(String initiator, long createdBy) {
        insertSup(9161, "催办供应商甲", "张三", "4402****9161");
        // 夹具联系人手机号写死 (uk_sup_contact_phone), 第二家落桩前先把第一家的号挪开
        jdbc.update("update sup_contact set phone = '13800009161' where id = 9161");
        insertSup(9162, "催办供应商乙", "李四", "4402****9162");
        insertProject(9161, "PRJ-U1", "催办项目");
        insertApply(9361, "SA-2612-901", 9161, "催办供应商甲", 9161, MONTH, 1, 1, "镇江嘉创", 3, "1000");
        insertApply(9362, "SA-2612-902", 9162, "催办供应商乙", 9161, MONTH, 4, 1, "镇江嘉创", 3, "2000");
        insertApply(9363, "SA-2612-903", 9161, "催办供应商甲", 9161, MONTH, 5, 1, "镇江嘉创", 3, "3000");
        insertApply(9364, "SA-2611-904", 9161, "催办供应商甲", 9161, "2026-11", 1, 1, "镇江嘉创", 3, "4000");
        jdbc.update("update settle_apply set initiator_name = ?, created_by = ? where id between 9361 and 9364",
                initiator, createdBy);
    }

    @Test
    @SuppressWarnings("unchecked")
    void urgeSendsOneSiteMessageToThePmOnlyAndKeepsTheLog() {
        seedUndone(PM_NAME, pmUser);
        // 预览: 只组装不发不留痕
        String preview = post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH, "note", NOTE, "preview", true));
        assertThat(code(preview)).isEqualTo("OK");
        assertThat(data(preview)).containsEntry("title", TITLE).containsEntry("body", BODY).containsEntry("log", null);
        assertThat(count("select count(*) from sys_message where msg_type = '" + URGE + "'")).isZero();
        assertThat(count("select count(*) from settle_urge_log")).isZero();

        // 实发 (带回预览原文对账): 回的正文与预览一字不差, 留痕照写, 渠道恒站内消息
        String out = post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH, "note", NOTE,
                "expectTitle", TITLE, "expectBody", BODY));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("title", TITLE).containsEntry("body", BODY);
        Map<String, Object> log = (Map<String, Object>) data(out).get("log");
        assertThat(log).containsEntry("pm", PM_NAME).containsEntry("month", MONTH).containsEntry("by", SMOKE_NAME)
                .containsEntry("note", NOTE);
        assertThat((List<String>) log.get("channels")).containsExactly("站内消息");
        assertThat(count("select count(*) from settle_urge_log")).isEqualTo(1);

        // 被催人恰好一条, 内容即预览原文; 操作人/旁观账号/其他管理员都收不到 (催办不挂 ADMIN 受众)
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select receiver_id, title, content, jump_url from sys_message where msg_type = '" + URGE + "'");
        assertThat(rows).hasSize(1);
        assertThat(((Number) rows.get(0).get("receiver_id")).longValue()).isEqualTo(pmUser);
        assertThat(rows.get(0)).containsEntry("title", TITLE).containsEntry("content", BODY)
                .containsEntry("jump_url", "/settle");
    }

    @Test
    @SuppressWarnings("unchecked")
    void channelsCollapseToInAppAndBlankNoteStillSends() {
        seedUndone(PM_NAME, pmUser);
        // 渠道缺省 / 只带空白与重复的站内消息 → 都落单条站内消息; 说明可空 (正文以「。」收尾)
        String bare = post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH));
        assertThat(code(bare)).isEqualTo("OK");
        assertThat(data(bare).get("body")).isEqualTo(BODY.substring(0, BODY.length() - NOTE.length()));
        assertThat((List<String>) ((Map<String, Object>) data(bare).get("log")).get("channels")).containsExactly("站内消息");
        String dup = post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH,
                "channels", List.of("站内消息", " 站内消息 ", "")));
        assertThat((List<String>) ((Map<String, Object>) data(dup).get("log")).get("channels")).containsExactly("站内消息");
        assertThat(count("select count(*) from sys_message where msg_type = '" + URGE + "' and receiver_id = " + pmUser))
                .isEqualTo(2);
    }

    @Test
    void stalePreviewIsRejectedWithoutWritingAnything() {
        seedUndone(PM_NAME, pmUser);
        // 弹窗展示后数据变了 (这里用旧正文模拟): 组装结果与看过的不同 → STL-0031, 不发不留痕
        String out = post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH, "note", NOTE,
                "expectTitle", TITLE, "expectBody", BODY.replace("还有 2 张", "还有 3 张")));
        assertThat(code(out)).isEqualTo("STL-0031");
        assertThat(message(out)).isEqualTo("催办消息内容刚刚有变化，请确认新的预览后再发送");
        assertThat(count("select count(*) from sys_message where msg_type = '" + URGE + "'")).isZero();
        assertThat(count("select count(*) from settle_urge_log")).isZero();
    }

    @Test
    void nothingUndoneOrNoAccountIsRejectedWithoutWritingAnything() {
        // 当月没有未完成申请 → STL-0029 (预览同拒)
        assertThat(code(post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH, "preview", true))))
                .isEqualTo("STL-0029");
        assertThat(message(post("/api/settle/urge-pm", Map.of("pm", PM_NAME, "month", MONTH))))
                .isEqualTo(PM_NAME + " 在 " + MONTH + " 没有未完成的结算申请，不用催办");
        // 有未完成, 但发起账号已停用且没有同名启用账号 → STL-0030
        long gone = ensureUser("urge_gone", "已停用负责人", SMOKE_PASSWORD);
        jdbc.update("update sys_user set status = 1 where id = ?", gone);
        seedUndone("已停用负责人", gone);
        String out = post("/api/settle/urge-pm", Map.of("pm", "已停用负责人", "month", MONTH));
        assertThat(code(out)).isEqualTo("STL-0030");
        assertThat(message(out)).isEqualTo("催办消息发不出去：找不到「已停用负责人」的可用账号");
        assertThat(count("select count(*) from sys_message where msg_type = '" + URGE + "'")).isZero();
        assertThat(count("select count(*) from settle_urge_log")).isZero();
    }

    private int count(String sql) {
        Integer n = jdbc.queryForObject(sql, Integer.class);
        return n == null ? 0 : n;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> data(String body) {
        return JsonPath.parse(body).read("$.data");
    }
}
