package com.jc.oa;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 商务退回 OA 端到端集成测试: 预检零副作用 + 四类在途态差异化留痕/通知 + BT 整批连带展开 +
 * 原因共用/逐单覆盖 + 版本号递增。真库 + Cookie 会话 + 真实通知路由。
 */
@SuppressWarnings("unchecked")
class SettleBizReturnFlowTest extends BizReturnTestSupport {

    private static final String PREVIEW = "/api/settle/biz-return-preview";
    private static final String BATCH = "/api/settle/biz-return-batch";
    private static final String OWNER_USER = "br_flow_owner";
    private static final String OWNER_NAME = "链测·" + OWNER_USER;

    private String owner;

    @BeforeEach
    void seed() {
        insertBizSup(9101, "商务退回供应商甲", "张三");
        insertBizSup(9102, "商务退回供应商乙", "李四");
        insertBizSup(9103, "商务退回供应商丙", "王五");
        insertProject(9101, "PRJ-BR", "商务退回项目", "管理员", OWNER_NAME);
        owner = roleSession(OWNER_USER, "business", "[\"act:settle.reject\"]");
    }

    @Test
    void previewIsSideEffectFreeThenStatusOneReturnsWithoutSupplierNotice() {
        insertApply(9301, "SA-2612-B01", 9101, "商务退回供应商甲", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "400");
        insertApply(9302, "SA-2612-B02", 9102, "商务退回供应商乙", 9101, "2026-12", 1, 1, "镇江嘉创", 3, "600");
        Map<String, Object> req = returnBody("调价退回", false,
                List.of(item("SA-2612-B01"), itemWithReason("SA-2612-B02", "个别原因")));
        String preview = postAs(owner, PREVIEW, req);
        assertThat(code(preview)).isEqualTo("OK");
        Map<String, Object> pv = data(preview);
        assertThat(pv).containsEntry("totalApplies", 2).containsEntry("totalUnits", 2)
                .containsEntry("reversibleCount", 2).containsEntry("needConfirmCount", 0)
                .containsEntry("blockedCount", 0).containsEntry("supplierCount", 2)
                .containsEntry("reversibleAmount", "1000.00").containsEntry("hasBatchExpansion", false);
        assertThat(stepCount(9301)).isZero();
        assertThat(applyStatus(9301)).isEqualTo(1);
        assertThat(messageCount("settle_rejected", "SA-2612-B01")).isZero();
        assertThat(messageCount("settle_biz_returned", "SA-2612-B01")).isZero();

        String out = postAs(owner, BATCH, req);
        assertThat(code(out)).isEqualTo("OK");
        Map<String, Object> res = data(out);
        assertThat(res).containsEntry("result", "ALL_SUCCESS").containsEntry("successCount", 2)
                .containsEntry("skippedCount", 0).containsEntry("successAmount", "1000.00");
        assertReturned(9301, 2, "调价退回");
        assertReturned(9302, 2, "个别原因");
        List<Map<String, Object>> steps1 = steps(9301);
        assertThat(steps1).hasSize(1).first().satisfies(s -> assertThat(s)
                .containsEntry("node", "商务审批").containsEntry("ok", false)
                .containsEntry("who", OWNER_NAME).containsEntry("note", "调价退回"));
        assertThat(messageCount("settle_rejected", "SA-2612-B01")).isPositive();
        assertThat(messageCount("settle_rejected", "SA-2612-B02")).isPositive();
        assertThat(messageCount("settle_biz_returned", "SA-2612-B01")).isZero();
    }

    @Test
    void statusTwoThreeFourRequireCommunicationAndNotifySupplierOnly() {
        insertApply(9311, "SA-2612-B11", 9101, "商务退回供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9312, "SA-2612-B12", 9102, "商务退回供应商乙", 9101, "2026-12", 3, 1, "镇江嘉创", 3, "500");
        insertApply(9313, "SA-2612-B13", 9103, "商务退回供应商丙", 9101, "2026-12", 4, 1, "镇江嘉创", 3, "600");
        List<Map<String, Object>> items = List.of(item("SA-2612-B11"), item("SA-2612-B12"),
                item("SA-2612-B13"));
        String preview = postAs(owner, PREVIEW, returnBody("调价退回", false, items));
        Map<String, Object> pv = data(preview);
        assertThat(pv).containsEntry("reversibleCount", 0).containsEntry("needConfirmCount", 3)
                .containsEntry("blockedCount", 0);
        String skip = postAs(owner, BATCH, returnBody("调价退回", false, items));
        assertThat(code(skip)).isEqualTo("OK");
        assertThat(data(skip)).containsEntry("result", "ALL_SKIPPED").containsEntry("successCount", 0)
                .containsEntry("skippedCount", 3);
        assertThat(applyStatus(9311)).isEqualTo(2);
        assertThat(stepCount(9311)).isZero();
        assertThat(messageCount("settle_biz_returned", "SA-2612-B11")).isZero();

        String out = postAs(owner, BATCH, returnBody("调价退回", true, items));
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("result", "ALL_SUCCESS").containsEntry("successCount", 3);
        for (int id : List.of(9311, 9312, 9313)) {
            assertReturned(id, 2, "调价退回");
            List<Map<String, Object>> steps = steps(id);
            assertThat(steps).hasSize(1).first().satisfies(s -> assertThat(s)
                    .containsEntry("node", "商务退回").containsEntry("role", "商务专员")
                    .containsEntry("ok", false).containsEntry("who", OWNER_NAME)
                    .containsEntry("note", "调价退回；已与供应商沟通"));
        }
        assertThat(messageCount("settle_rejected", "SA-2612-B11")).isPositive();
        for (long supId : List.of(9101L, 9102L, 9103L)) {
            String code = "SA-2612-B1" + (supId - 9100);
            assertThat(supplierMessageCount(supId, code)).isPositive();
        }
        assertNoRoutedToGmOrFin();
    }

    private void assertNoRoutedToGmOrFin() {
        assertThat(jdbc.queryForObject("select count(*) from sys_message where msg_type = 'settle_biz_returned' "
                + "and receiver_id not in (select id from sys_user where username in ('s9101','s9102','s9103'))",
                Long.class)).isZero();
        // settle_rejected 只发发起人 + ADMIN 全知受众 (V180), 不旁路到总经办/财务/供应商
        assertThat(jdbc.queryForObject("select count(*) from sys_message m "
                + "where m.msg_type = 'settle_rejected' and m.content like '%SA-2612-B1%' "
                + "and m.receiver_id <> ? and m.receiver_id not in "
                + "(select ur.user_id from sys_user_role ur join sys_role r on r.id = ur.role_id "
                + "where r.role_key = 'admin')", Long.class, smokeUserId))
                .isZero();
    }

    @Test
    void btBatchPartialRequestExpandsWholeBatchAndNotifiesEverySupplier() {
        insertApply(9321, "SA-2612-B21", 9101, "商务退回供应商甲", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "400");
        insertApply(9322, "SA-2612-B22", 9102, "商务退回供应商乙", 9101, "2026-12", 2, 1, "镇江嘉创", 3, "600");
        jdbc.update("update settle_apply set batch_code = 'BT-2612-B1' where id in (9321, 9322)");
        Map<String, Object> req = returnBody("调价退回", true, item("SA-2612-B21"));
        Map<String, Object> pv = data(postAs(owner, PREVIEW, req));
        assertThat(pv).containsEntry("totalApplies", 2).containsEntry("totalUnits", 1)
                .containsEntry("reversibleCount", 2).containsEntry("hasBatchExpansion", true);
        List<Map<String, Object>> units = (List<Map<String, Object>>) pv.get("units");
        assertThat(units).hasSize(1);
        assertThat(units.get(0)).containsEntry("batchKey", "BT-2612-B1").containsEntry("expanded", true);
        List<Map<String, Object>> pvItems = (List<Map<String, Object>>) units.get(0).get("items");
        assertThat(pvItems).extracting(m -> m.get("code")).containsExactly("SA-2612-B21", "SA-2612-B22");
        assertThat(pvItems).extracting(m -> m.get("expanded")).containsExactly(false, true);

        String out = postAs(owner, BATCH, req);
        assertThat(code(out)).isEqualTo("OK");
        assertThat(data(out)).containsEntry("result", "ALL_SUCCESS").containsEntry("successCount", 2);
        assertReturned(9321, 2, "调价退回");
        assertReturned(9322, 2, "调价退回");
        assertThat(supplierMessageCount(9101, "SA-2612-B21")).isPositive();
        assertThat(supplierMessageCount(9102, "SA-2612-B22")).isPositive();
        List<Map<String, Object>> units2 = (List<Map<String, Object>>) data(out).get("units");
        assertThat(units2).hasSize(1).first().satisfies(u -> assertThat(u)
                .containsEntry("batchCode", "BT-2612-B1").containsEntry("newVersion", 2));
    }

    private long supplierMessageCount(long supId, String applyCode) {
        return jdbc.queryForObject("select count(*) from sys_message where msg_type = 'settle_biz_returned' "
                + "and receiver_id = (select id from sys_user where username = ?) and content like ?",
                Long.class, "s" + supId, "%" + applyCode + "%");
    }

    private void assertReturned(long id, int version, String note) {
        Map<String, Object> row = jdbc.queryForMap("select status, version, remark, reject_note "
                + "from settle_apply where id = ?", id);
        assertThat(row).containsEntry("status", 6).containsEntry("version", version)
                .containsEntry("remark", note).containsEntry("reject_note", note);
    }

    private int applyStatus(long id) {
        return jdbc.queryForObject("select status from settle_apply where id = ?", Integer.class, id);
    }

    private int stepCount(long id) {
        return jdbc.queryForObject("select count(*) from settle_apply_step where apply_id = ?",
                Integer.class, id);
    }

    private List<Map<String, Object>> steps(long id) {
        return jdbc.queryForList("select s.node, s.operator_name as who, s.comment as note, "
                + "case when s.action = 3 then false else true end as ok, "
                + "case s.node when '商务退回' then '商务专员' when '商务审批' then '商务专员' else '' end as role "
                + "from settle_apply_step s where s.apply_id = ? order by s.id", id);
    }

    private static Map<String, Object> item(String id) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("id", id);
        return out;
    }

    private static Map<String, Object> itemWithReason(String id, String reason) {
        Map<String, Object> out = item(id);
        out.put("reason", reason);
        return out;
    }

    private static Map<String, Object> returnBody(String reason, boolean communicated,
            Map<String, Object> item) {
        List<Map<String, Object>> items = new ArrayList<>();
        items.add(item);
        return returnBody(reason, communicated, items);
    }

    private static Map<String, Object> returnBody(String reason, boolean communicated,
            List<Map<String, Object>> items) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("reason", reason);
        out.put("communicatedWithSupplier", communicated);
        out.put("items", items);
        return out;
    }
}
