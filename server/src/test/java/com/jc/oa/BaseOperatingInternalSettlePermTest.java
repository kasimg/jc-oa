package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * Ticket 05 权限隔离测试:
 * - 项目经理仅可从项目侧查看/维护本人项目内部结算，不可越权看其他项目或基地经营侧
 * - 基地侧受 BaseAccessScopeService + baseoperating.view / baseoperating.task 双重约束
 * - 无写点（仅 view）禁写；普通员工与供应商门户全拦
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class BaseOperatingInternalSettlePermTest extends BaseOperatingTaskTestSupport {

    private String viewOnlyCookie;
    private String otherPmCookie;
    private String supplierCookie;
    private String otherProjectCode;
    private long otherDetailId;

    @BeforeEach
    void setupPermFixtures() {
        cleanPermFixtures();

        insertEmp("bot_view_a", "SEED-BOT-11", "甲基地只读员", DEPT_BASE_A);
        grantPoints("bot_view_a", "bot_role_view_a", "menu:base-operating", "act:baseoperating.view");
        viewOnlyCookie = loginSession("bot_view_a", PASSWORD);

        insertEmp("bot_pm_other", "SEED-BOT-12", "他项目经理", DEPT_HQ);
        grantPoints("bot_pm_other", "bot_role_pm_other", "act:project.price", "act:settle.apply");
        otherPmCookie = loginSession("bot_pm_other", PASSWORD);

        otherProjectCode = "P-OTHER-IS";
        long custId = jdbc.queryForObject("select customer_id from prj_project where code = ?", Long.class, PROJECT_CODE);
        jdbc.update("""
                insert into prj_project (code, name, customer_id, pm, pms, biz_owner, biz_owners, start_on, status, deleted)
                values (?, '他人项目', ?, '他项目经理', '["他项目经理"]'::jsonb, '他项目商务', '["他项目商务"]'::jsonb, current_date, 1, false)
                """, otherProjectCode, custId);
        long otherPid = jdbc.queryForObject("select id from prj_project where code = ?", Long.class, otherProjectCode);
        jdbc.update("insert into prj_pricing (project_id, supplier_id, data_type, unit, stage, sort_no, disabled) "
                + "values (?, null, '文本标注', '条', '标注', 1, false)", otherPid);
        otherDetailId = jdbc.queryForObject(
                "select id from prj_pricing where project_id = ? and supplier_id is null and deleted = false limit 1",
                Long.class, otherPid);
        jdbc.update("insert into prj_pricing_base (project_id, execution_detail_id, base_id, ap_price, sort_no) "
                + "values (?, ?, ?, 2.00, 1)", otherPid, otherDetailId, opBaseB);

        jdbc.update("delete from sys_user where username = 's8899'");
        jdbc.update("insert into sys_user (username, nickname, password, user_type, status, deleted) "
                + "values ('s8899', '测试供应商', ?, 1, 0, false)", testPasswordEncoder.encode(PASSWORD));
        grantPoints("s8899", "bot_role_supplier", "act:bill.upload");
        supplierCookie = loginSession("s8899", PASSWORD);
    }

    @AfterEach
    void cleanPermFixtures() {
        cleanTables("base_internal_settlement_log", "base_internal_settlement_line", "base_internal_settlement");
        jdbc.update("delete from prj_pricing_base where project_id in (select id from prj_project where code = 'P-OTHER-IS')");
        jdbc.update("delete from prj_pricing where project_id in (select id from prj_project where code = 'P-OTHER-IS')");
        jdbc.update("delete from prj_project where code = 'P-OTHER-IS'");
        jdbc.update("delete from sys_user_role where user_id in "
                + "(select id from sys_user where username in ('s8899', 'bot_view_a', 'bot_pm_other'))");
        jdbc.update("delete from sys_user where username = 's8899'");
        jdbc.update("delete from sys_role_menu where role_id in "
                + "(select id from sys_role where role_key in ('bot_role_supplier', 'bot_role_view_a', 'bot_role_pm_other'))");
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key in ('bot_role_supplier', 'bot_role_view_a', 'bot_role_pm_other'))");
        jdbc.update("delete from sys_role where role_key in ('bot_role_supplier', 'bot_role_view_a', 'bot_role_pm_other')");
    }

    @Test
    void projectManagerOwnProjectAllowed_otherProjectAndBaseSideDenied() {
        String pmWriteOk = postAs(pmOpCookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", "5", "unitPrice", "1.50"));
        assertThat(code(pmWriteOk)).as(pmWriteOk).isEqualTo("OK");

        String pmReadOk = fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?projectCode=" + PROJECT_CODE + "&ym=2026-12",
                pmOpCookie);
        assertThat(code(pmReadOk)).isEqualTo("OK");
        assertThat(rows(pmReadOk)).hasSize(1);

        assertThat(code(fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?baseId=" + opBaseA + "&ym=2026-12",
                pmOpCookie))).isEqualTo("BASEOP-1007");
        assertThat(code(fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?projectCode=" + otherProjectCode + "&ym=2026-12",
                pmOpCookie))).isEqualTo("BASEOP-1007");
        assertThat(code(postAs(pmOpCookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", otherProjectCode, "baseId", opBaseB, "attributionMonth", "2026-12",
                "pricingDetailId", otherDetailId, "approvedQty", "5", "unitPrice", "2.00"))))
                .isEqualTo("BASEOP-1059");
        assertThat(code(postAs(otherPmCookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", "5", "unitPrice", "1.50"))))
                .isEqualTo("BASEOP-1059");
    }

    @Test
    void baseScopeAndPointBoundaries_viewOnlyCantWrite_supplierAndEmployeeDenied() {
        assertThat(code(postAs(leadACookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", otherProjectCode, "baseId", opBaseB, "attributionMonth", "2026-12",
                "pricingDetailId", otherDetailId, "approvedQty", "5", "unitPrice", "2.00"))))
                .isEqualTo("BASEOP-1001");
        assertThat(code(fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?baseId=" + opBaseB + "&ym=2026-12",
                leadACookie))).isEqualTo("BASEOP-1001");

        String viewRead = fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?baseId=" + opBaseA + "&ym=2026-12",
                viewOnlyCookie);
        assertThat(code(viewRead)).isEqualTo("OK");
        assertThat(JsonPath.parse(viewRead).read("$.data.rows[0].canEdit", Boolean.class)).isFalse();
        assertThat(statusOf(viewOnlyCookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", "5", "unitPrice", "1.50")))
                .isEqualTo(403);

        assertThat(code(fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?baseId=" + opBaseA, empACookie)))
                .isEqualTo("BASEOP-1007");
        assertThat(statusOf(empACookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", "5", "unitPrice", "1.50")))
                .isEqualTo(403);

        String supList = fetchAs(BaseOperatingInternalSettleTest.IS_LIST + "?baseId=" + opBaseA, supplierCookie);
        assertThat(code(supList)).isEqualTo("BASEOP-1007");
        assertThat(JsonPath.parse(supList).read("$.data", Object.class)).isNull();
        assertThat(statusOf(supplierCookie, BaseOperatingInternalSettleTest.IS_LINE_SAVE, Map.of(
                "projectCode", PROJECT_CODE, "baseId", opBaseA, "attributionMonth", "2026-12",
                "pricingDetailId", detail1Id, "approvedQty", "5", "unitPrice", "1.50")))
                .isEqualTo(403);
    }
}
