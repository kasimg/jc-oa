package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算申请整批原子流转测试公共夹具: 两家供应商同批 (BT-)、商务/供应商/总经办/财务会话、
 * 通知清理与回读助手。场景表见 docs/任务计划-settle-apply-batch-2026-12-21.md §3.1。
 */
abstract class SettleBatchAtomicBase extends SettleTestSupport {

    protected static final String BUSINESS_NAME = "批商务";
    protected static final String SUP_A_CONTACT = "甲对接";
    protected static final String SUP_B_CONTACT = "乙对接";
    protected static final String TPL_SUBMITTED = "settle_apply_submitted";
    protected static final String TPL_SUP_CONFIRM = "supplier_confirm";
    protected static final String TPL_GM = "settle_apply_gm";
    protected static final String TPL_FIN = "settle_apply_fin";
    protected static final String TPL_DONE = "settle_apply_done";
    protected static final String TPL_REJECTED = "settle_rejected";

    protected long projectId;
    protected long bizUserId;
    protected long supAUser;
    protected long supBUser;
    protected long gmUserId;
    protected long finUserId;
    protected String bizUser = "bt_at_biz";
    protected String supA = "s9101";
    protected String supB = "s9102";
    protected String gmUser = "bt_at_gm";
    protected String finUser = "bt_at_fin";

    private List<Map<String, Object>> carrierSnapshot;

    @BeforeEach
    void seedBatchFixtures() {
        cleanNotices();
        insertSup(9101, "批原子供应商甲", SUP_A_CONTACT, "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "批原子供应商乙", SUP_B_CONTACT, "4402****9102");
        projectId = insertProject(9101, "PRJ-BTA", "批原子项目");
        insertSupItem(projectId, 9101, "内容审核", "条", "");
        insertSupItem(projectId, 9102, "内容审核", "条", "");
        jdbc.update("update prj_project set biz_owners = jsonb_build_array(?), biz_owner = ? where id = ?",
                BUSINESS_NAME, BUSINESS_NAME, projectId);
        snapshotCarriers();
        // 测试库只跑迁移无 seed 载体, 按角色补最小点集 (S6 商务驳回点 = V328 同值)
        seedRolePoints("business", List.of("act:settle.apply", "act:settle.bizApprove", "act:settle.reject"));
        // 门户会话在 S7 演驳回 (需持 reject 点); confirm 供 S2/S4/S10/S12 确认
        seedRolePoints("supplier", List.of("act:settle.confirm", "act:settle.reject"));
        seedRolePoints("gm", List.of("act:settle.approve"));
        seedRolePoints("finance", List.of("act:settle.finApprove"));
        bizUserId = userWithRole(bizUser, BUSINESS_NAME, "business", 0);
        supAUser = userWithRole(supA, "批门户甲", "supplier", 1);
        supBUser = userWithRole(supB, "批门户乙", "supplier", 1);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9101 and is_main = true", supAUser);
        jdbc.update("update sup_contact set user_id = ? where supplier_id = 9102 and is_main = true", supBUser);
        gmUserId = userWithRole(gmUser, "批总经办", "gm", 0);
        finUserId = userWithRole(finUser, "批财务", "finance", 0);
    }

    @AfterEach
    void restoreRoleCarriers() {
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' "
                + "and biz_id in (select id from sys_role where role_key in "
                + "('business','supplier','gm','finance'))");
        if (carrierSnapshot == null) {
            return;
        }
        for (Map<String, Object> row : carrierSnapshot) {
            jdbc.update("insert into sys_field_data (biz_object, biz_id, data) "
                    + "values ('sysadmin.role', ?, ?::jsonb)",
                    row.get("biz_id"), String.valueOf(row.get("data")));
        }
    }

    /** 一批两家 (A=9101 在前, B=9102 在后); draft=true 草稿态 (0), false 提交态 (1) */
    protected String[] createBatchBoth(boolean draft) {
        String out = post("/api/settle/create-batch", Map.of("items", List.of(
                createReq(9101, draft), createReq(9102, draft))));
        assertThat(code(out)).as(out).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(out).read("$.data");
        return rows.stream().map(r -> (String) r.get("id")).toArray(String[]::new);
    }

    private Map<String, Object> createReq(long supId, boolean draft) {
        return Map.of("proj", "PRJ-BTA", "sup", "S-%04d".formatted((int) supId),
                "month", "2026-11", "payMonth", "2026-12", "payer", "镇江嘉创",
                "way", "月中月末各半", "note", "", "asDraft", draft,
                "lines", List.of(Map.of("type", "内容审核", "unit", "条", "qty", 10,
                        "price", 100, "amount", "", "bonus", 0, "note", "")));
    }

    /** 带指定会话 POST (业务失败恒 HTTP 200, 判码交给 envelope) */
    protected String postAs(String username, String path, Object body) {
        String session = loginSession(username, SMOKE_PASSWORD);
        var resp = rest.exchange(path, org.springframework.http.HttpMethod.POST,
                new org.springframework.http.HttpEntity<>(body, cookieHeader(session)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        return resp.getBody();
    }

    protected int applyStatus(String code) {
        Integer status = jdbc.queryForObject("select status from settle_apply where code = ?",
                Integer.class, code);
        return status == null ? -1 : status;
    }

    protected int applyVersion(String code) {
        Integer version = jdbc.queryForObject("select version from settle_apply where code = ?",
                Integer.class, code);
        return version == null ? -1 : version;
    }

    protected long stepCount(String code, String node, int action, int version) {
        return jdbc.queryForObject("select count(*) from settle_apply_step s "
                + "join settle_apply a on a.id = s.apply_id where a.code = ? and s.node = ? "
                + "and s.action = ? and s.version = ?", Long.class, code, node, action, version);
    }

    protected long totalStepCount(String code) {
        return jdbc.queryForObject("select count(*) from settle_apply_step s "
                + "join settle_apply a on a.id = s.apply_id where a.code = ?", Long.class, code);
    }

    protected long messageCount(String type, long receiverId, String codePart) {
        return jdbc.queryForObject("select count(*) from sys_message where msg_type = ? "
                + "and receiver_id = ? and content like ?", Long.class, type, receiverId,
                "%" + codePart + "%");
    }

    protected String lastStepWho(String code, String node) {
        return jdbc.queryForObject("select s.operator_name from settle_apply_step s "
                + "join settle_apply a on a.id = s.apply_id where a.code = ? and s.node = ? "
                + "order by s.id desc limit 1", String.class, code, node);
    }

    protected String applyNote(String code) {
        return jdbc.queryForObject("select remark from settle_apply where code = ?", String.class, code);
    }

    protected String applyRejectNote(String code) {
        return jdbc.queryForObject("select reject_note from settle_apply where code = ?", String.class, code);
    }

    protected String applyBatch(String code) {
        return jdbc.queryForObject("select batch_code from settle_apply where code = ?", String.class, code);
    }

    protected long applyId(String code) {
        Long id = jdbc.queryForObject("select id from settle_apply where code = ?", Long.class, code);
        return id == null ? -1 : id;
    }

    protected Map<String, Object> applyRowFromApi(String code) {
        return applyRow(code);
    }

    /** 系统消息放行/回读用: 清本链六模板的站内信与送达行 */
    private void cleanNotices() {
        String types = "'" + String.join("','", TPL_SUBMITTED, TPL_SUP_CONFIRM, TPL_GM, TPL_FIN,
                TPL_DONE, TPL_REJECTED) + "'";
        jdbc.update("delete from sys_message_status where message_id in "
                + "(select id from sys_message where msg_type in (" + types + "))");
        jdbc.update("delete from sys_message where msg_type in (" + types + ")");
    }

    private void snapshotCarriers() {
        carrierSnapshot = jdbc.queryForList(
                "select biz_id, data from sys_field_data where biz_object = 'sysadmin.role' "
                        + "and biz_id in (select id from sys_role where role_key in "
                        + "('business','supplier','gm','finance'))");
    }

    private void seedRolePoints(String roleKey, List<String> acts) {
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?",
                Long.class, roleKey);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id = ?", roleId);
        String points = acts.stream().map(a -> "\"" + a + "\"").reduce((a, b) -> a + "," + b).orElse("");
        jdbc.update("""
                insert into sys_field_data (biz_object, biz_id, data)
                values ('sysadmin.role', ?, jsonb_build_object('base', ?, 'points',
                            ('[' || ? || ']')::jsonb))
                """, roleId, roleKey, points);
    }

    protected long userWithRole(String username, String nickname, String roleKey, int userType) {
        long id = ensureUser(username, nickname, SMOKE_PASSWORD);
        jdbc.update("update sys_user set nickname = ?, user_type = ? where id = ?", nickname, userType, id);
        Long roleId = jdbc.queryForObject("select id from sys_role where role_key = ?",
                Long.class, roleKey);
        jdbc.update("delete from sys_user_role where user_id = ?", id);
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", id, roleId);
        return id;
    }
}
