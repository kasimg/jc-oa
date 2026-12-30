package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 供应商变更 → 商务总监定向通知 (U02 / 甲方口头①, 契约 supplier.md §2 change-submit):
 * V190 收编走 NotifyWriteService 基座 (supplier_change_submit/approved/rejected 三枚模板,
 * 文案在库可改)、jump_url 带 ?tab=change 深链、正文报供应商/单号/涉及项目；
 * 查不到可用的商务总监账号时「变更单照落、一条不发」(不阻断纪律)。
 */
public class SupplierChangeNotifyTest extends SupplierTestSupport {

    /** 测试库只跑 Flyway: V4 预置的还是旧 key，seed 的改名 UPDATE 不在链上，用例自己收敛一次 */
    private void alignRoleKey() {
        jdbc.execute("update sys_role set role_key = 'bdirector' where role_key = 'business-director'");
    }

    /** 项目桩回收: submitChange 给的 9401 显式 id 桩不回收会残留到跑在其后的域 ——
     *  AssetDomainReadEndpointTest 同 id 直插 on conflict do nothing 被静默吞掉,
     *  projectName 断言空串 (2026-10-22 Mac 执行序债定凶, 桩随用例还) */
    @AfterEach
    void cleanProjectStub() {
        jdbc.update("delete from prj_pricing where project_id = 9401");
        jdbc.update("delete from prj_project where id = 9401");
    }

    /** 建/复用商务总监账号并挂 role 7; status 1 = 停用档 (不该收到) */
    private long bizDirector(String username, int status) {
        alignRoleKey();
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password, must_change_password)
                values (?, ?, 0, ?, ?, false)
                on conflict (username) where not deleted do nothing
                """, username, "商务总监冒烟·" + username, status,
                passwordEncoder.encode("NotifySmoke1"));
        long id = jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
        jdbc.update("""
                insert into sys_user_role (user_id, role_id)
                select ?, r.id from sys_role r where r.role_key = 'bdirector'
                on conflict (user_id, role_id) do nothing
                """, id);
        return id;
    }

    private List<Map<String, Object>> messagesFor(long userId) {
        return jdbc.queryForList("""
                select msg_type, title, content, jump_url, sender_id
                from sys_message where receiver_id = ? order by id
                """, userId);
    }

    /** 启用主档 + 提交一次改名变更, 回变更单号 */
    private String submitChange(long supId, String name, long projectId, String projName) {
        insertSupplier(supId, name, 0);
        String code = "S-0" + supId;
        post("/api/supplier/save", profileBody(code, name));
        if (projectId > 0) {
            jdbc.update("""
                    insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                    OVERRIDING SYSTEM VALUE values (91880007, '供应商通知桩客户', 'SUPN-C9188', 0, '管理员', '管理员')
                    on conflict (id) do nothing
                    """);
            jdbc.update("insert into prj_project (id, code, name, start_on, status, customer_id,"
                    + " pm, pms, biz_owners, biz_owner, created_by, created_at)"
                    + " OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', 1, 91880007,"
                    + " '管理员', '[\"管理员\"]'::jsonb, '[\"管理员\"]'::jsonb, '管理员', ?, now())"
                    + " on conflict (id) do nothing", projectId, "P-NOTIFY-" + projectId, projName, smokeUserId);
            jdbc.update("insert into prj_pricing (project_id, supplier_id, data_type, unit)"
                    + " values (?, ?, '语音转写', '条')", projectId, supId);
        }
        post("/api/supplier/change-submit", profileBody(code, name + "·供应商改"));
        return (String) ((Map<String, Object>) ((List<?>) supplierRow(code).get("changeReqs")).get(0)).get("id");
    }

    @Test
    void submitNotifiesBizDirectorWithProjectAndDeepLink() {
        long dir = bizDirector("notify_dir_1", 0);
        String reqCode = submitChange(940, "通知档甲", 9401, "语音标注一期");
        List<Map<String, Object>> rows = messagesFor(dir);
        assertThat(rows).hasSize(1);
        Map<String, Object> msg = rows.get(0);
        assertThat(msg).containsEntry("msg_type", "supplier_change_submit")
                .containsEntry("title", "供应商信息变更待商务确认")
                .containsEntry("jump_url", "/supplier/S-0940?tab=change");   // 编号口径 = S- + id 四位零填充
        assertThat((String) msg.get("content"))
                .contains("通知档甲").contains(reqCode).contains("语音标注一期");
        // 定向投递 ≠ 广播: 提交人 (冒烟 admin) 自己不该收到这条
        assertThat(messagesFor(smokeUserId)).isEmpty();
    }

    @Test
    void emptyShellSupplierSaysSoInsteadOfListingProjects() {
        long dir = bizDirector("notify_dir_2", 0);
        submitChange(941, "通知档乙", 0, null);
        Map<String, Object> msg = messagesFor(dir).get(0);
        assertThat((String) msg.get("content")).contains("还没挂在任何项目上");
    }

    @Test
    void disabledBizDirectorReceivesNothing() {
        long dir = bizDirector("notify_dir_3", 1);
        submitChange(942, "通知档丙", 0, null);
        assertThat(messagesFor(dir)).isEmpty();
    }

    @Test
    void noBizDirectorAccountStillPersistsReq() {
        alignRoleKey();
        jdbc.update("delete from sys_user_role where role_id = (select id from sys_role where role_key = 'bdirector')");
        jdbc.update("delete from sys_message where msg_type = 'supplier_change_submit'");
        submitChange(943, "通知档丁", 0, null);
        // 没收件人 ≠ 业务失败: 变更单照落库, 消息一条不发
        assertThat(jdbc.queryForObject(
                "select count(*) from sys_message where msg_type = 'supplier_change_submit'",
                Integer.class)).isZero();
        assertThat((List<?>) supplierRow("S-0943").get("changeReqs")).hasSize(1);
    }

    @Test
    void portalActivationSendsNothing() {
        long dir = bizDirector("notify_dir_4", 0);
        Map<String, Object> invited = invite("通知档戊");
        String sid = (String) invited.get("id");
        postAnon("/api/portal/activate", Map.of("token", invited.get("token"),
                "password", "Portal123"));
        // 2026-10-16 BP2 B 案翻案: 激活不建单不通知 (旧版激活建空初始完善单并通知商务) ——
        // 商务的行动闸移到首填单, change-submit 落单时才定向通知 (submitNotifies 用例已钉)
        assertThat(supplierRow(sid).get("status")).isEqualTo("待供应商完善");
        assertThat(messagesFor(dir)).isEmpty();
    }

    // ------------------------------------------------------------------
    // F162 审批方向反向投递 (SRC SupplierDetail.vue req 支): confirm/reject
    // 都发该档启用门户账号, 驳回正文带原因; 文案两枚逐字取 SRC。
    // ------------------------------------------------------------------

    /** 建/复用该档门户账号 (s00xx, user_type=1); status 1 = 停用档 (不该收到) */
    private long portalAccount(long supId, int status) {
        String username = "s" + String.format("%04d", supId);
        jdbc.update("""
                insert into sys_user (username, nickname, user_type, status, password, must_change_password)
                values (?, ?, 1, ?, ?, false)
                on conflict (username) where not deleted do nothing
                """, username, "门户冒烟·" + username, status,
                passwordEncoder.encode("Portal123"));
        return jdbc.queryForObject("select id from sys_user where username = ?", Long.class, username);
    }

    @Test
    void reviewRejectNotifiesPortalAccountWithReason() {
        long dir = bizDirector("notify_dir_5", 0);
        long portal = portalAccount(950, 0);
        String reqCode = submitChange(950, "通知档己", 0, null);
        // submit 方向的通知既有用例已钉, 清场后专断 reject 方向
        jdbc.update("delete from sys_message where receiver_id = ?", dir);
        String res = post("/api/supplier/change-review",
                Map.of("id", "S-0950", "req", reqCode, "action", "reject", "reason", "证照已过期"));
        assertThat(code(res)).isEqualTo("OK");
        List<Map<String, Object>> rows = messagesFor(portal);
        assertThat(rows).hasSize(1);
        Map<String, Object> msg = rows.get(0);
        assertThat(msg).containsEntry("msg_type", "supplier_change_rejected")
                .containsEntry("title", "信息变更被驳回")
                .containsEntry("jump_url", "supplier/S-0950");
        assertThat((String) msg.get("content")).isEqualTo(reqCode + "：证照已过期");
        // 反向通知只发供应商侧: 商务总监不因 reject 再收一条
        assertThat(messagesFor(dir)).isEmpty();
    }

    @Test
    void reviewConfirmNotifiesPortalAccount() {
        long portal = portalAccount(951, 0);
        String reqCode = submitChange(951, "通知档庚", 0, null);
        String res = post("/api/supplier/change-review",
                Map.of("id", "S-0951", "req", reqCode, "action", "confirm"));
        assertThat(code(res)).isEqualTo("OK");
        Map<String, Object> msg = messagesFor(portal).get(0);
        assertThat(msg).containsEntry("msg_type", "supplier_change_approved")
                .containsEntry("title", "信息变更已生效")
                .containsEntry("jump_url", "supplier/S-0951");
        assertThat((String) msg.get("content")).isEqualTo(reqCode + "：主档已更新");
    }

    /** V190 收编的核心验收钉: 管理端改模板标题, 下一笔业务消息即用新文案 (直投时代改了不生效) */
    @Test
    void templateEditTakesEffectOnNextSubmit() {
        long dir = bizDirector("notify_dir_6", 0);
        jdbc.update("update sys_msg_template set title_tpl = '「{reqCode}」等待商务确认' "
                + "where msg_type = 'supplier_change_submit'");
        try {
            String reqCode = submitChange(953, "通知档壬", 0, null);
            Map<String, Object> msg = messagesFor(dir).get(0);
            assertThat(msg).containsEntry("msg_type", "supplier_change_submit")
                    .containsEntry("title", "「" + reqCode + "」等待商务确认");
        } finally {
            // 回默认标题, 免得同 JVM 后续用例随模板漂移 (SettleNotifyChainTest 同纪律)
            jdbc.update("update sys_msg_template set title_tpl = default_title "
                    + "where msg_type = 'supplier_change_submit'");
        }
    }

    @Test
    void noEnabledPortalAccountStillPersistsReview() {
        long portal = portalAccount(952, 1);   // 只建停用档 → 无可用收件人
        String reqCode = submitChange(952, "通知档辛", 0, null);
        String res = post("/api/supplier/change-review",
                Map.of("id", "S-0952", "req", reqCode, "action", "reject", "reason", "资料不全"));
        assertThat(code(res)).isEqualTo("OK");
        // 没收件人 ≠ 审批失败: 一条不发, 申请单照常落到已驳回
        assertThat(jdbc.queryForObject(
                "select count(*) from sys_message where receiver_id = ?", Integer.class, portal)).isZero();
        assertThat(jdbc.queryForObject(
                "select state from sup_change_req where code = ?", String.class, reqCode))
                .isEqualTo("已驳回");
    }
}
