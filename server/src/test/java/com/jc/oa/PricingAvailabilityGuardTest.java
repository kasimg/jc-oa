package com.jc.oa;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpMethod;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 计价项启停边界 (ticket 02): 已发生业务不能原地更换环节/类型/单位(仅陈述锁定事实),
 * 仍可改价、队列、备注并可停用; 历史引用、挂载、删除保护保留; 未发生业务仅挂载改单位须确认清价留痕;
 * 越权修改被拒且不改状态.
 */
@SuppressWarnings("unchecked")
class PricingAvailabilityGuardTest extends PricingAvailabilitySupport {

    private static final String T1 = "语音转写";
    private static final String U1 = "条";
    private static final String U2 = "张";

    private record Single(String code, String name, String cs, String stage, String cp, String detail,
            long supId, String supName) {
    }

    private Single single(String label, long supId) {
        String stage = label + sfx;
        String cs = saveStage(label + "客户" + sfx, List.of(stage));
        String name = label + "项目" + sfx;
        String created = createFlat(name, List.of(cs), List.of(
                row(cs, T1, U1, null, 10, 100, 2, null,
                        List.of(detail(stage, T1, U1, 5, 0)))));
        assertThat(code(created)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        String cp = read(created, "$.data.pricingRows[0].id", String.class);
        String detail = read(created, "$.data.pricingRows[0].stages[0].details[0].id", String.class);
        String supName = label + "供应商" + sfx;
        assertThat(code(mount(code, supId, supName,
                List.of(mountItem(detail, T1, U1, stage, 3))))).isEqualTo("OK");
        return new Single(code, name, cs, stage, cp, detail, supId, supName);
    }

    private String update(Single s, String rowType, Object ar, String detailUnit, String detailAp,
            String detailDone, boolean detailDisabled, boolean rowDisabled) {
        return update(s, rowType, ar, detailUnit, detailAp, detailDone, detailDisabled, rowDisabled, false);
    }

    private String update(Single s, String rowType, Object ar, String detailUnit, String detailAp,
            String detailDone, boolean detailDisabled, boolean rowDisabled, boolean confirmReset) {
        Map<String, Object> d = detailFull(s.detail(), s.stage(), T1, detailUnit, "Q2", "R2",
                detailAp, detailDone, detailDisabled);
        Map<String, Object> body = updateFlat(s.code(), s.name(), List.of(s.cs()), List.of(
                rowWithId(s.cp(), s.cs(), rowType, U1, "Q2", ar, 100, 2, "R2", List.of(d), rowDisabled)),
                confirmReset);
        return post("/api/project/update", body);
    }

    @Test
    void businessReferencesBlockInPlaceKeyEditsButAllowPriceQueueRemarkAndDisable() {
        Single s = single("守卫", 97807);
        long applyId = lockBusiness(s);
        assertKeyEditsBlocked(s);
        assertAllowedEdits(s);
        assertThat(code(post("/api/project/update", updateFlat(s.code(), s.name(), List.of(s.cs()),
                List.of(), false)))).isEqualTo("PRJ-0044");
        String disabled = update(s, T1, 12, U1, "6", "1", true, true);
        assertDisabledRetainsRefs(s, disabled, applyId);
    }

    private long lockBusiness(Single s) {
        long cpId = Long.parseLong(s.cp());
        long d1 = Long.parseLong(s.detail());
        assertThat(code(post("/api/settle/customer-save", Map.of(
                "project", s.code(), "month", "2026-12", "startOn", "2026-12-01", "endOn", "2026-12-07",
                "lines", List.of(Map.of("customerPricingId", s.cp(), "ar", 10, "qty", 1)))))).isEqualTo("OK");
        jdbc.update("update prj_pricing set done_manual = 1 where id = ?", d1);
        long applyId = insertSettleApply(pidOf(s.code()), s.supId(), s.supName(), "AV-" + sfx, 1);
        insertSettleLine(applyId, d1);
        jdbc.update("insert into base_task (project_id, base_id, title, status, stage, data_type, unit, deleted) "
                + "values (?, ?, '基地任务', 1, ?, ?, ?, false)",
                pidOf(s.code()), insertBaseInfo("守卫基地" + sfx), s.stage(), T1, U1);
        assertThat(cpId).isPositive();
        return applyId;
    }

    private void assertKeyEditsBlocked(Single s) {
        String rowBlocked = update(s, "文本情感", 10, U1, "5", "1", false, false);
        assertThat(code(rowBlocked)).isEqualTo("PRJ-0044");
        assertThat(read(rowBlocked, "$.message", String.class))
                .contains("客户结算").doesNotContain("停用").doesNotContain("新增");
        String detailBlocked = update(s, T1, 10, U2, "5", "1", false, false);
        assertThat(code(detailBlocked)).isEqualTo("PRJ-0044");
        assertThat(read(detailBlocked, "$.message", String.class))
                .contains("已有完成量").contains("结算申请").contains("基地任务")
                .doesNotContain("停用").doesNotContain("新增");
    }

    private void assertAllowedEdits(Single s) {
        String edited = update(s, T1, 12, U1, "6", "1", false, false);
        assertThat(code(edited)).as(edited).isEqualTo("OK");
        assertThat(read(edited, "$.data.pricingRows[0].ar", String.class)).isEqualTo("12");
        assertThat(read(edited, "$.data.pricingRows[0].queue", String.class)).isEqualTo("Q2");
        assertThat(read(edited, "$.data.pricingRows[0].remark", String.class)).isEqualTo("R2");
        assertThat(read(edited, "$.data.pricingRows[0].stages[0].details[0].ap", String.class))
                .isEqualTo("6");
        assertThat(read(edited, "$.data.pricingRows[0].stages[0].details[0].queue", String.class))
                .isEqualTo("Q2");
        assertThat(read(edited, "$.data.pricingRows[0].stages[0].details[0].remark", String.class))
                .isEqualTo("R2");
    }

    private void assertDisabledRetainsRefs(Single s, String disabled, long applyId) {
        assertThat(code(disabled)).as(disabled).isEqualTo("OK");
        assertThat(read(disabled, "$.data.pricingRows[0].disabled", Boolean.class)).isTrue();
        assertThat(read(disabled, "$.data.pricingRows[0].stages[0].details[0].disabled", Boolean.class))
                .isTrue();
        assertThat(list(disabled, "$.data.parties[0].items")).hasSize(1);
        assertThat(jdbc.queryForObject("select count(*) from settle_apply_line where apply_id = ?",
                Long.class, applyId)).isEqualTo(1L);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line "
                + "where customer_pricing_id = ?", Long.class, Long.parseLong(s.cp()))).isEqualTo(1L);
    }

    @Test
    void unauthorizedUpdateCannotChangeAvailability() {
        Single s = single("越权", 97809);
        long cpId = Long.parseLong(s.cp());
        long d1 = Long.parseLong(s.detail());
        ensureUser("pav_emp_" + sfx, "越权用户", "Pav123");
        Long uid = jdbc.queryForObject("select id from sys_user where username = ?", Long.class,
                "pav_emp_" + sfx);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        String other = loginSession("pav_emp_" + sfx, "Pav123");
        Map<String, Object> body = updateFlat(s.code(), s.name(), List.of(s.cs()), List.of(
                rowWithId(s.cp(), s.cs(), T1, U1, null, 10, 100, 2, null,
                        List.of(detailWithId(s.detail(), s.stage(), T1, U1, 5, 0, false)), true)), false);
        ResponseEntity<String> resp = rest.exchange("/api/project/update", HttpMethod.POST,
                new HttpEntity<>(body, cookieHeader(other)), String.class);
        assertThat(resp.getStatusCode().value()).isEqualTo(403);
        assertThat(jdbc.queryForObject("select disabled from prj_customer_pricing where id = ?",
                Boolean.class, cpId)).isFalse();
        assertThat(jdbc.queryForObject("select disabled from prj_pricing where id = ?",
                Boolean.class, d1)).isFalse();
    }

    @Test
    void mountedZeroBusinessUnitEditRequiresConfirmCancelKeepsStateConfirmClearsWithTrail() {
        Single s = single("改单位", 97808);
        String rejected = update(s, T1, 10, U2, "5", "0", false, false);
        assertThat(code(rejected)).isEqualTo("PRJ-0076");
        assertThat(read(rejected, "$.message", String.class)).contains(s.supName());
        assertUnitRejectLeavesState(s);
        String ok = update(s, T1, 10, U2, "5", "0", false, false, true);
        assertUnitConfirmClears(s, ok);
    }

    private void assertUnitRejectLeavesState(Single s) {
        assertThat(jdbc.queryForObject("select unit from prj_pricing where id = ?::bigint",
                String.class, s.detail())).isEqualTo(U1);
        Map<String, Object> mount = jdbc.queryForMap("select unit, ap_price from prj_pricing "
                + "where project_id = ? and supplier_id = ? and deleted = false", pidOf(s.code()), s.supId());
        assertThat(mount).containsEntry("unit", U1);
        assertThat(new BigDecimal(String.valueOf(mount.get("ap_price")))).isEqualByComparingTo("3");
    }

    private void assertUnitConfirmClears(Single s, String ok) {
        assertThat(code(ok)).as(ok).isEqualTo("OK");
        assertThat(read(ok, "$.data.pricingRows[0].stages[0].details[0].unit", String.class)).isEqualTo(U2);
        assertThat(read(ok, "$.data.parties[0].items[0].unit", String.class)).isEqualTo(U2);
        assertThat(read(ok, "$.data.parties[0].items[0].ap", Object.class)).isNull();
        assertThat(list(ok, "$.data.parties[0].items[0].ranges")).isEmpty();
        assertThat(jdbc.queryForObject("select count(*) from prj_change_log where project_id = ? "
                + "and detail like '%清空%'", Long.class, pidOf(s.code()))).isGreaterThan(0L);
        assertThat(jdbc.queryForObject("select count(*) from pricing_history where project_id = ? "
                + "and change_reason like '%计价单位%'", Long.class, pidOf(s.code()))).isGreaterThan(0L);
    }
}
