package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 金额权限闸 (2026-12-04 生产事故): 无金额权限的操作人确认含金额字段 (税点/注册资金/分成比/营收)
 * 变更 → SUP-0025 整单拒绝, 主档不动、申请单保持待确认; 非金额变更照常, 有金额权限照常。
 */
class SupplierMoneyConfirmTest extends SupplierTestSupport {

    /** 建一个已完成初始 save 的启用档 */
    private String established(String name, long id) {
        insertSupplier(id, name, 0);
        post("/api/supplier/save", profileBody("S-0" + id, name));
        return "S-0" + id;
    }

    /** 提交变更并回读首单编号 */
    private String submit(String sid, Map<String, Object> body) {
        post("/api/supplier/change-submit", body);
        List<?> reqs = (List<?>) supplierRow(sid).get("changeReqs");
        return (String) ((Map<?, ?>) reqs.get(0)).get("id");
    }

    /** 无金额权限的供应商编辑角色 (pm 基线 = money=false, 仅变更审核点) */
    private void bindMoneyLessRole() {
        jdbc.update("delete from sys_user_role where user_id = ?", smokeUserId);
        jdbc.update("delete from sys_role where role_key = 'role_sup_moneyless'");
        jdbc.update("insert into sys_role (role_key, name, order_num, data_scope, status, is_preset, remark) "
                + "values ('role_sup_moneyless', '无金额权限测试档', 9999, 5, 0, false, 'test')");
        Long roleId = jdbc.queryForObject(
                "select id from sys_role where role_key = 'role_sup_moneyless'", Long.class);
        seedRoleCarrier("role_sup_moneyless", "pm", "act:supplier.edit");
        jdbc.update("insert into sys_user_role (user_id, role_id) values (?, ?)", smokeUserId, roleId);
    }

    private Integer vatOf(long id) {
        return jdbc.queryForObject("select vat_rate from sup_supplier where id = ?", Integer.class, id);
    }

    @Test
    void moneyChangeConfirmRejectedWithoutMoneyPermission() {
        String sid = established("金额闸档甲", 970);
        Map<String, Object> body = profileBody(sid, "金额闸档甲");
        body.put("taxRate", "1%");
        String reqCode = submit(sid, body);
        bindMoneyLessRole();
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm")))).isEqualTo("SUP-0025");
        // 整单不生效: 主档税点与申请单状态都停在原处
        assertThat(vatOf(970)).isEqualTo(6);
        assertThat(jdbc.queryForObject("select state from sup_change_req where code = ?", String.class, reqCode))
                .isEqualTo("待商务确认");
        // 同一张单换成有金额权限的操作人 (admin) → 生效
        grantAdminRole(SMOKE_USER);
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm")))).isEqualTo("OK");
        assertThat(vatOf(970)).isEqualTo(1);
    }

    @Test
    void nonMoneyChangeConfirmStillPassesWithoutMoneyPermission() {
        String sid = established("金额闸档乙", 971);
        Map<String, Object> body = profileBody(sid, "金额闸档乙");
        body.put("people", 9);
        String reqCode = submit(sid, body);
        bindMoneyLessRole();
        assertThat(code(post("/api/supplier/change-review",
                Map.of("id", sid, "req", reqCode, "action", "confirm")))).isEqualTo("OK");
        assertThat(jdbc.queryForObject("select headcount from sup_supplier where id = 971", Integer.class))
                .isEqualTo(9);
    }
}