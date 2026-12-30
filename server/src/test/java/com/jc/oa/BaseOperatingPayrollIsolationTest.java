package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 基地薪酬三层隔离、初始化、管理区剔除与权限范围认证测试 (V463 ticket 07).
 */
@Tag("data-safety")
class BaseOperatingPayrollIsolationTest extends BaseOperatingPayrollTestSupport {

    private static final String ITEMS_PATH = PREFIX + "/items" + PARAM_BASE_ID;
    private static final String ITEM_SAVE_PATH = PREFIX + "/item/save" + PARAM_BASE_ID;
    private static final String TPLS_PATH = PREFIX + "/templates" + PARAM_BASE_ID;
    private static final String TPL_SAVE_PATH = PREFIX + "/template/save" + PARAM_BASE_ID;
    private static final String ARCHIVES_PATH = PREFIX + "/archives" + PARAM_BASE_ID;
    private static final String CALC_PATH = PREFIX + "/monthly/calculate" + PARAM_BASE_ID;

    @Test
    void initAndThreeLayerIsolation_seedItemsWithoutCopyingHq_andAllowSameNames() {
        toggleOperating(baseA, true);
        toggleOperating(baseA, true); // 幂等
        toggleOperating(baseB, true);

        List<Map<String, Object>> itemsA = rowList(fetchAs(ITEMS_PATH + baseA, cookiePayrollA));
        List<Map<String, Object>> itemsB = rowList(fetchAs(ITEMS_PATH + baseB, adminCookie));
        assertThat(itemsA).extracting(r -> String.valueOf(r.get("name")))
                .containsExactly("基本工资", "基地项目绩效", "补贴", "扣款", "个人所得税");
        assertThat(itemsB).hasSize(5);
        assertThat(itemsA.stream().filter(r -> "基地项目绩效".equals(r.get("name"))).findFirst().orElseThrow()
                .get("valueKind")).isEqualTo(17);

        List<Map<String, Object>> tplsA = JsonPath.read(fetchAs(TPLS_PATH + baseA, cookiePayrollA), "$.data.rows.rows");
        assertThat(tplsA).extracting(r -> String.valueOf(r.get("name"))).containsExactly("基地标准月度工资表");
        assertThat(bopJdbc.queryForObject("select count(*) from hros_sal_archive where zone = 2", Integer.class))
                .as("启用基地经营核算绝不复制总部定薪").isZero();

        String dupName = "基地测试津贴-" + System.nanoTime();
        assertThat(code(postAs(cookiePayrollA, ITEM_SAVE_PATH + baseA, Map.of("name", dupName, "category", 1))))
                .isEqualTo("OK");
        assertThat(code(postAs(adminCookie, ITEM_SAVE_PATH + baseB, Map.of("name", dupName, "category", 1))))
                .isEqualTo("OK");
        assertThat(code(postAs(cookieHqPayroll, "/api/payroll/item/save", Map.of("name", dupName, "category", 1))))
                .isEqualTo("OK");
        assertThat(rowList(fetchAs(ITEMS_PATH + baseA, cookiePayrollA))).hasSize(6);
        // 清理管理区临时新增项, 避免污染同 fork 后续测试对预置项数的断言
        bopJdbc.update("delete from hros_sal_item where zone = 0 and name = ?", dupName);

        assertConstraintEnforced();
    }

    private void assertConstraintEnforced() {
        assertThatThrownBy(() -> bopJdbc.update(
                "insert into hros_sal_item (zone, base_id, name, category) values (2, null, '非法无基地', 1)"))
                .isInstanceOf(DataIntegrityViolationException.class);
        assertThatThrownBy(() -> bopJdbc.update(
                "insert into hros_sal_item (zone, base_id, name, category) values (0, ?, '非法管理区带基地', 1)", baseA))
                .isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void hqZoneExclusion_blocksEnabledBase_keepsNonEnabledLegacyBase() {
        toggleOperating(baseA, true);

        Long hqBasicId = bopJdbc.queryForObject(
                "select id from hros_sal_item where name = '基本工资' and zone = 0 and deleted = false", Long.class);
        String rejectResp = postAs(cookieHqPayroll, HQ_ARCHIVE_SAVE, Map.of(
                "employeeId", String.valueOf(empA1Id),
                "enableDate", "2026-04-01",
                "source", 1,
                "items", List.of(Map.of("itemId", String.valueOf(hqBasicId), "amount", 5000))));
        assertThat(code(rejectResp)).isEqualTo("SAL-1141");

        String legacyResp = postAs(cookieHqPayroll, HQ_ARCHIVE_SAVE, Map.of(
                "employeeId", String.valueOf(empC1Id),
                "enableDate", "2026-04-01",
                "source", 1,
                "items", List.of(Map.of("itemId", String.valueOf(hqBasicId), "amount", 4800))));
        assertThat(code(legacyResp)).isEqualTo("OK");

        String hqList = fetchAs(HQ_ARCHIVES + "?page=1&size=200", cookieHqPayroll);
        List<Map<String, Object>> hqRows = JsonPath.read(hqList, "$.data.rows.rows");
        assertThat(hqRows).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(empC1Id))
                .doesNotContain(String.valueOf(empA1Id), String.valueOf(empA2Id));
    }

    @Test
    void authAndScopeIsolation_blocksViewPayConfirmCrossBase_allowsConcurrentMgr() {
        toggleOperating(baseA, true);
        toggleOperating(baseB, true);

        assertThat(code(fetchAs(ITEMS_PATH + baseA, cookieViewOnly))).isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookieViewOnly, ITEM_SAVE_PATH + baseA, Map.of("name", "越权", "category", 1)))
                .isEqualTo(403);
        assertThat(code(fetchAs(ITEMS_PATH + baseA, cookiePayConfirm))).isEqualTo("BASEOP-1007");
        assertThat(statusOf(cookiePayConfirm, CALC_PATH + baseA, Map.of("groupId", "1", "year", 2026, "month", 3)))
                .isEqualTo(403);

        assertThat(code(fetchAs(PREFIX + "/items", cookiePayrollA))).isEqualTo("BASEOP-1003");
        assertThat(code(fetchAs(ITEMS_PATH + baseB, cookiePayrollA))).isEqualTo("BASEOP-1001");
        assertThat(code(fetchAs(ITEMS_PATH + baseC, cookiePayrollA))).isEqualTo("BASEOP-1002");

        List<Map<String, Object>> bItems = rowList(fetchAs(ITEMS_PATH + baseB, adminCookie));
        String bItemId = String.valueOf(bItems.get(0).get("id"));
        assertThat(code(postAs(cookiePayrollA, ITEM_SAVE_PATH + baseA,
                Map.of("id", bItemId, "name", "篡改跨基地项目", "category", 1)))).isEqualTo("SAL-1001");

        String bTplResp = fetchAs(TPLS_PATH + baseB, adminCookie);
        String bTplId = String.valueOf(JsonPath.<List<Map<String, Object>>>read(bTplResp, "$.data.rows.rows")
                .get(0).get("id"));
        assertThat(code(postAs(cookiePayrollA, PREFIX + "/template/delete" + PARAM_BASE_ID + baseA,
                Map.of("id", bTplId)))).isEqualTo("SAL-1011");

        assertConcurrentMgrScopeWorks();
    }

    private void assertConcurrentMgrScopeWorks() {
        assertThat(code(fetchAs(ARCHIVES_PATH + baseA, cookieMgr))).isEqualTo("BASEOP-1001");
        String grant = postAs(adminCookie, USER_SCOPE_URL,
                Map.of("userId", userMgrId, "scopeMode", "SPECIFIED", "baseIds", List.of(baseA)));
        assertThat(code(grant)).isEqualTo("OK");

        String aArchives = fetchAs(ARCHIVES_PATH + baseA, cookieMgr);
        assertThat(code(aArchives)).isEqualTo("OK");
        List<Map<String, Object>> mgrRows = JsonPath.read(aArchives, "$.data.rows.rows");
        assertThat(mgrRows).extracting(r -> String.valueOf(r.get("employeeId")))
                .contains(String.valueOf(empA1Id), String.valueOf(empA2Id))
                .doesNotContain(String.valueOf(empB1Id), String.valueOf(empC1Id));

        assertThat(code(postAs(cookieMgr, ITEM_SAVE_PATH + baseA, Map.of("name", "兼管补贴", "category", 1))))
                .isEqualTo("OK");
        assertThat(code(fetchAs(ITEMS_PATH + baseB, cookieMgr))).isEqualTo("BASEOP-1001");
        assertThat(code(postAs(cookieMgr, TPL_SAVE_PATH + baseB,
                Map.of("name", "跨基地模板", "itemIds", List.of("1"))))).isEqualTo("BASEOP-1001");
    }
}
