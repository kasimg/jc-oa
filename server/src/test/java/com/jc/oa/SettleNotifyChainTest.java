package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import java.util.HashMap;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算状态流转站内信 (2026-10-20): 提交/商务通过/供应商确认/总经办/财务/完成/驳回 七个时点
 * 各命中一条路由, 收件人分别为商务负责人 / 供应商账号 / 权限点持有人 / 发起人。
 * 真 HTTP + 真 PG: 断言落库行 (sys_message) 而不是调用次数 —— 收件人解析错了也照样「调用过」。
 */
public class SettleNotifyChainTest extends SettleTestSupport {

    private static final String SUBMITTED = "settle_apply_submitted";
    private static final String SUPPLIER_CONFIRM = "supplier_confirm";
    private static final String GM = "settle_apply_gm";
    private static final String FIN = "settle_apply_fin";
    private static final String DONE = "settle_apply_done";
    private static final String REJECTED = "settle_rejected";

    @BeforeEach
    void cleanNotices() {
        String types = "'" + String.join("','", SUBMITTED, SUPPLIER_CONFIRM, GM, FIN, DONE, REJECTED) + "'";
        jdbc.update("delete from sys_message_status where message_id in "
                + "(select id from sys_message where msg_type in (" + types + "))");
        jdbc.update("delete from sys_message where msg_type in (" + types + ")");
        // 同 JVM 里模板编辑用例可能改过正文, 这里回到 default_*, 免得断言随执行顺序漂
        jdbc.update("update sys_msg_template set title_tpl = default_title, "
                + "content_tpl = default_content where msg_type in (" + types + ")");
    }

    @Test
    void createAndPassChainNotifiesEveryNode() {
        insertSup(9151, "通知供应商", "张三", "4402****9151");
        insertProject(9151, "PRJ-N1", "通知项目");
        insertSupItem(9151, 9151, "语音转写", "条", "");
        // 商务负责人按昵称反查账号; 冒烟账号既是发起人又是商务负责人
        jdbc.update("update prj_project set biz_owners = jsonb_build_array(?) where id = 9151",
                SMOKE_NAME);
        long supplierUser = ensureUser("s9151", "门户供应商通知", SMOKE_PASSWORD);
        jdbc.update("update sys_user set user_type = 1 where id = ?", supplierUser);
        seedRolePoints("gm", "act:settle.approve");
        seedRolePoints("finance", "act:settle.finApprove");
        long gmUser = userWithRole("notify_gm", "通知总经办", "gm");
        long finUser = userWithRole("notify_fin", "通知财务", "finance");
        long adminUser = userWithRole("notify_admin", "通知管理员", "admin");
        String code = createSubmitted("PRJ-N1", "S-9151");

        // ① 提交 → 商务负责人 (冒烟账号); V171 起站内信 jump_url 带单号 (app 深链直达详情)
        assertMessage(SUBMITTED, smokeUserId, code, "/settle?id=" + code, "待您审批");
        // ⓪ 管理员全知 (V180): ADMIN 受众派生行与原行同模板同渠道同跳转, admin 角色账号同收
        assertMessage(SUBMITTED, adminUser, code, "/settle?id=" + code, "待您审批");
        // ② 商务通过 → 供应商账号 (s9151)
        assertThat(code(post("/api/settle/pass", Map.of("id", code)))).isEqualTo("OK");
        assertMessage(SUPPLIER_CONFIRM, supplierUser, code, "/settle", "待您确认");
        // ③ 供应商确认 → 总经办权限点持有人
        assertThat(code(post("/api/settle/pass", Map.of("id", code)))).isEqualTo("OK");
        assertMessage(GM, gmUser, code, "/settle?id=" + code, "已完成供应商确认");
        assertMessage(GM, adminUser, code, "/settle?id=" + code, "已完成供应商确认");
        // ④ 总经办通过 → 财务权限点持有人
        assertThat(code(post("/api/settle/pass", Map.of("id", code)))).isEqualTo("OK");
        assertMessage(FIN, finUser, code, "/settle?id=" + code, "已完成总经办审批");
        // ⑤ 财务通过 → 发起人 + 供应商双端
        assertThat(code(post("/api/settle/pass", Map.of("id", code)))).isEqualTo("OK");
        assertMessage(DONE, smokeUserId, code, "/settle?id=" + code, "已结算完成");
        assertMessage(DONE, supplierUser, code, "/settle", "已结算完成");
        assertMessage(DONE, adminUser, code, "/settle?id=" + code, "已结算完成");
    }

    @Test
    void rejectNotifiesInitiatorWithNodeAndReason() {
        insertSup(9152, "驳回供应商", "李四", "4402****9152");
        insertProject(9152, "PRJ-N2", "驳回项目");
        insertSupItem(9152, 9152, "语音转写", "条", "");
        String code = createSubmitted("PRJ-N2", "S-9152");
        assertThat(code(post("/api/settle/reject", Map.of("id", code, "note", "金额有误"))))
                .isEqualTo("OK");
        Map<String, Object> msg = messageOf(REJECTED, smokeUserId, code);
        assertThat(String.valueOf(msg.get("content"))).contains("商务审批").contains("金额有误");
        assertThat(msg.get("jump_url")).isEqualTo("/settle?id=" + code);
    }

    @Test
    void draftDoesNotNotifyUntilSubmitted() {
        insertSup(9153, "草稿供应商", "王五", "4402****9153");
        insertProject(9153, "PRJ-N3", "草稿项目");
        insertSupItem(9153, 9153, "语音转写", "条", "");
        jdbc.update("update prj_project set biz_owners = jsonb_build_array(?) where id = 9153",
                SMOKE_NAME);
        post("/api/settle/create", Map.of(
                "proj", "PRJ-N3", "sup", "S-9153", "month", "2026-09", "payMonth", "2026-10",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 1,
                        "price", 1,
                        "amount", "", "bonus", 0, "note", "")), "asDraft", true));
        Integer count = jdbc.queryForObject(
                "select count(*) from sys_message where msg_type in (?, ?)",
                Integer.class, SUBMITTED, SUPPLIER_CONFIRM);
        assertThat(count).isZero();
    }

    /** 发起闸 STL-0026 (2026-10-29): 没有可投递商务负责人的单发出来就是哑单 (通知全静默+商务格无人能过),
     *  草稿一体源头拒。V178 库闸已保名单非空, 这里造真哑单形状 = 名单里的人全是失效账号 */
    @Test
    void createWithoutBizOwnerRejectedAtSource() {
        insertSup(9154, "哑单供应商", "赵六", "4402****9154");
        insertProject(9154, "PRJ-N4", "哑单项目");
        jdbc.update("update prj_project set biz_owners = '[\"已离职不存在的人\"]'::jsonb, "
                + "biz_owner = '已离职不存在的人' where id = 9154");
        Map<String, Object> body = new HashMap<>(Map.of(
                "proj", "PRJ-N4", "sup", "S-9154", "month", "2026-09", "payMonth", "2026-10",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 1,
                        "price", 1, "amount", "", "bonus", 0, "note", ""))));
        assertThat(code(post("/api/settle/create", body))).isEqualTo("STL-0026");
        body.put("asDraft", true);
        assertThat(code(post("/api/settle/create", body))).isEqualTo("STL-0026");
    }

    // ---------- 夹具 ----------

    @SuppressWarnings("unchecked")
    private String createSubmitted(String projCode, String supCode) {
        post("/api/settle/create", Map.of(
                "proj", projCode, "sup", supCode, "month", "2026-09", "payMonth", "2026-10",
                "payer", "镇江嘉创", "way", "月末全付",
                "lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 100,
                        "price", 10, "amount", "", "bonus", 0, "note", "")), "asDraft", false));
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("settleApplies");
        assertThat(rows).isNotEmpty();
        return (String) rows.get(0).get("id");
    }

    private void assertMessage(String type, long receiver, String applyCode, String jump, String hint) {
        Map<String, Object> msg = messageOf(type, receiver, applyCode);
        assertThat(msg.get("jump_url")).isEqualTo(jump);
        assertThat(String.valueOf(msg.get("content"))).contains(applyCode).contains(hint);
        assertThat(String.valueOf(msg.get("content"))).doesNotContain("{");
    }

    private Map<String, Object> messageOf(String type, long receiver, String applyCode) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "select title, content, jump_url from sys_message "
                        + "where msg_type = ? and receiver_id = ? and content like ? order by id desc",
                type, receiver, "%" + applyCode + "%");
        assertThat(rows).as("模板 %s 应收件人 %s", type, receiver).isNotEmpty();
        return rows.get(0);
    }

    private void seedRolePoints(String roleKey, String... acts) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?",
                Long.class, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?",
                roleId);
        String points = "[\"" + String.join("\",\"", acts) + "\"]";
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, jsonb_build_object('base', ?, 'points', ?::jsonb))
                """, roleId, roleKey, points);
    }

    private long userWithRole(String username, String nickname, String roleKey) {
        long id = ensureUser(username, nickname, SMOKE_PASSWORD);
        jdbc.update("insert into sys_user_role (user_id, role_id) "
                + "select ?, id from sys_role where role_key = ? "
                + "on conflict (user_id, role_id) do nothing", id, roleKey);
        return id;
    }
}
