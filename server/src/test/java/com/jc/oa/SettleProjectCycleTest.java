package com.jc.oa;

import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.core.io.FileSystemResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目级结算周期验收 (ticket 04): 周期读写与权限以项目为界; 同客户两个项目互不影响;
 * 升级样本继承客户级规则 (月→月, 跨月→跨月, 周结→手动指定, 未配置→月), 历史日期与待核实原状保留;
 * 仅自然月/跨月/手动指定, 跨月缺省 21/20 日。
 */
@SuppressWarnings("unchecked")
class SettleProjectCycleTest extends SettleCustomerPeriodTestSupport {

    private static final String V432 = "src/main/resources/db/migration/V432__project_settle_cycle.sql";
    private static final String V442 =
            "src/main/resources/db/migration/V442__project_settle_cycle_prune_unconfigured.sql";
    private static final String CODE = "PRJ-CYCLE-04";
    private static final String CODE_B = "PRJ-CYCLE-04B";
    private static final String NAME = "周期项目";

    @Test
    void projectCyclesAreIndependentWithinSameCustomerAndPermissionsEnforced() {
        oneLineProject(9102, CODE, NAME);
        oneLineProject(9103, CODE_B, "周期项目B");
        String biz = bizCookie();
        assertDefaultCycles(biz);
        String saved = saveCycle(biz, CODE, "custom", 21, 20);
        assertThat(code(saved)).isEqualTo("OK");
        assertThat(dataOf(saved)).containsEntry("type", "custom")
                .containsEntry("label", "每月21日至次月20日")
                .containsEntry("startDay", 21).containsEntry("endDay", 20);
        assertThat(cycleOf(biz, CODE)).containsEntry("type", "custom");
        assertThat(cycleOf(biz, CODE_B)).containsEntry("type", "monthly");
        assertUnauthorizedCannotSave();
        String manual = saveCycle(biz, CODE_B, "manual", null, null);
        assertThat(code(manual)).isEqualTo("OK");
        assertThat(dataOf(manual)).containsEntry("type", "manual")
                .containsEntry("label", "手动指定").containsEntry("startDay", null);
        assertThat(cycleOf(biz, CODE)).containsEntry("type", "custom");
        assertThat(cycleOf(biz, CODE_B)).containsEntry("type", "manual");
        assertCycleValidation(biz);
    }

    @Test
    void upgradeSampleInheritsCustomerCycleAndKeepsHistoricalDates() {
        Long legacyId = seedUpgradeSample();
        replayV432();
        replayV432(); // 幂等重放
        String biz = bizCookie();
        assertInheritedCycles(biz);
        assertHistoryKept(biz, legacyId);
        assertThat(code(saveCycle(biz, CODE, "custom", 21, 20))).isEqualTo("OK");
        replayV432();
        assertThat(cycleOf(biz, CODE)).containsEntry("type", "custom").containsEntry("startDay", 21);
        Map<String, Object> after = monthView(biz, CODE, "2026-11");
        assertThat(periodsOf(after)).singleElement().satisfies(p -> assertThat(p)
                .containsEntry("startOn", "2026-11-03").containsEntry("endOn", "2026-11-17"));
    }

    private void assertDefaultCycles(String biz) {
        assertThat(cycleOf(biz, CODE)).containsEntry("type", "monthly")
                .containsEntry("label", "自然月结").containsEntry("startDay", null)
                .containsEntry("endDay", null);
        assertThat(cycleOf(biz, CODE_B)).containsEntry("type", "monthly");
    }

    private void assertUnauthorizedCannotSave() {
        for (String unauthorized : List.of(pmCookie(), employeeCookie())) {
            String denied = saveCycle(unauthorized, CODE_B, "manual", null, null);
            assertThat(code(denied)).isEqualTo("STL-0041");
        }
        assertThat(cycleOf(bizCookie(), CODE_B)).containsEntry("type", "monthly");
    }

    private void assertCycleValidation(String biz) {
        assertThat(code(saveCycle(biz, CODE, "weekly", null, null))).isEqualTo("STL-0057");
        assertThat(code(saveCycle(biz, CODE, "yearly", null, null))).isEqualTo("STL-0057");
        assertThat(code(saveCycle(biz, CODE, "custom", 0, 20))).isEqualTo("STL-0057");
        assertThat(code(saveCycle(biz, CODE, "custom", 21, null))).isEqualTo("STL-0057");
        String defaulted = saveCycle(biz, CODE_B, "custom", null, null);
        assertThat(code(defaulted)).isEqualTo("OK");
        assertThat(dataOf(defaulted)).containsEntry("startDay", 21).containsEntry("endDay", 20)
                .containsEntry("label", "每月21日至次月20日");
    }

    private Long seedUpgradeSample() {
        oneLineProject(9102, CODE, NAME);
        oneLineProject(9103, CODE_B, "周结项目");
        oneLineProject(9104, "PRJ-CYCLE-04C", "跨月项目");
        oneLineProject(9105, "PRJ-CYCLE-04D", "未配置项目");
        oneLineProject(9106, "PRJ-CYCLE-04E", "同客户月结项目");
        insertCustomer(91880002, "CYCLE-C1", "月结客户");
        insertCustomer(91880003, "CYCLE-C2", "周结客户");
        insertCustomer(91880004, "CYCLE-C3", "跨月客户");
        insertCustomer(91880005, "CYCLE-C4", "未配置客户");
        setProjectCustomer(9102, 91880002);
        setProjectCustomer(9106, 91880002);
        setProjectCustomer(9103, 91880003);
        setProjectCustomer(9104, 91880004);
        setProjectCustomer(9105, 91880005);
        jdbc.update("insert into settle_customer_cycle (customer_id, cycle_type) values (91880002, 'monthly')");
        jdbc.update("insert into settle_customer_cycle (customer_id, cycle_type) values (91880003, 'weekly')");
        jdbc.update("insert into settle_customer_cycle (customer_id, cycle_type, start_day, end_day) "
                + "values (91880004, 'custom', 26, 25)");
        jdbc.update("insert into settle_customer (project_id, period, start_on, end_on, amount_total, source, "
                + "snapshot_owner, snapshot_owners) values (9102, '2026-11', DATE '2026-11-03', "
                + "DATE '2026-11-17', 10, 'CURRENT', '历史商务', '[\"历史商务\"]'::jsonb)");
        return jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, amount_total, source) values (9103, '2026-10', 50, 'LEGACY') returning id",
                Long.class);
    }

    private void assertInheritedCycles(String biz) {
        assertThat(cycleOf(biz, CODE)).containsEntry("type", "monthly").containsEntry("label", "自然月结");
        assertThat(cycleOf(biz, "PRJ-CYCLE-04E")).containsEntry("type", "monthly");
        assertThat(cycleOf(biz, CODE_B)).containsEntry("type", "manual").containsEntry("label", "手动指定");
        assertThat(cycleOf(biz, "PRJ-CYCLE-04C")).containsEntry("type", "custom")
                .containsEntry("label", "每月26日至次月25日").containsEntry("startDay", 26)
                .containsEntry("endDay", 25);
        assertThat(cycleOf(biz, "PRJ-CYCLE-04D")).containsEntry("type", "monthly");
        assertThat(cycleRows(9102)).isEqualTo(1);
        assertThat(cycleRows(9103)).isEqualTo(1);
        assertThat(cycleRows(9104)).isEqualTo(1);
        assertThat(cycleRows(9105)).isZero();
        assertThat(cycleRows(9106)).isEqualTo(1);
    }

    private int cycleRows(long projectId) {
        return jdbc.queryForObject("select count(*) from settle_project_cycle "
                + "where project_id = ? and deleted = false", Integer.class, projectId);
    }

    private void assertHistoryKept(String biz, Long legacyId) {
        Map<String, Object> stored = monthView(biz, CODE, "2026-11");
        assertThat(periodsOf(stored)).singleElement().satisfies(p -> assertThat(p)
                .containsEntry("startOn", "2026-11-03").containsEntry("endOn", "2026-11-17")
                .containsEntry("legacy", false).containsEntry("needsVerify", false));
        Map<String, Object> legacy = monthView(biz, CODE_B, "2026-10");
        assertThat(legacy).containsEntry("needsVerify", true);
        assertThat(periodsOf(legacy)).singleElement().satisfies(p -> assertThat(p)
                .containsEntry("startOn", "").containsEntry("endOn", "")
                .containsEntry("legacy", true).containsEntry("needsVerify", true));
        assertThat(idOf(periodsOf(legacy).get(0))).isEqualTo(legacyId);
    }

    private Map<String, Object> cycleOf(String session, String code) {
        return (Map<String, Object>) monthView(session, code, "2026-12").get("customerCycle");
    }

    private void insertCustomer(long id, String code, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 0, '管理员', '管理员')
                on conflict (id) do nothing
                """, id, name, code);
    }

    private void setProjectCustomer(long projectId, long customerId) {
        jdbc.update("update prj_project set customer_id = ? where id = ?", customerId, projectId);
    }

    private void replayV432() {
        for (String path : List.of(V432, V442)) {
            try (Connection conn = dataSource.getConnection()) {
                ScriptUtils.executeSqlScript(conn,
                        new EncodedResource(new FileSystemResource(path), StandardCharsets.UTF_8));
            } catch (Exception e) {
                throw new AssertionError("项目周期迁移重放失败: " + path, e);
            }
        }
    }
}
