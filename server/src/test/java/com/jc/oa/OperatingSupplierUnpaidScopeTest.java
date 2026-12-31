package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Tag;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 票 06: 供应商实际未付余额严格受项目可见范围与项目/客户/行业/负责人/经营核算状态筛选约束.
 * 两项目两客户: 甲(范围用户可见)欠 400, 乙(他人项目/已完成)欠 500 (甲供应商 300 + 乙供应商 200).
 */
@SuppressWarnings("unchecked")
@Tag("data-safety")
class OperatingSupplierUnpaidScopeTest extends OperatingTestSupport {

    private static final String A = "PRJ-OP-UNP-A";
    private static final String B = "PRJ-OP-UNP-B";
    private static final String PM_B = "别家PM乙";
    private static final String BIZ_B = "别人商务乙";
    private static final String CUST_B = "乙客户有限公司";

    @BeforeEach
    void seedBase() {
        insertSup(9101, "欠款供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        insertSup(9102, "欠款供应商乙", "李四", "4402****9102");
        jdbc.update("update sup_contact set phone = '13800009102' where supplier_id = 9102");
        jdbc.update("""
                insert into cus_customer (id, name, code, short_name, industry, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (91880002, ?, 'STL-C91882', '乙客户', '审核', 0,
                    '["别人商务乙"]'::jsonb, '别人商务乙')
                on conflict (id) do nothing
                """, CUST_B);
        ledgerProjectAs(9111, A, "欠款项目甲", PM_NICK, BIZ_NICK, "1", null, "采集");
        ledgerProjectAs(9112, B, "欠款项目乙", PM_B, BIZ_B, "1", null, null);
        jdbc.update("update prj_project set customer_id = 91880002, biz_owner = ?, biz_owners = ?::jsonb "
                + "where id = 9112", BIZ_B, "[\"" + BIZ_B + "\"]");
        assertOk(savePeriod(cookie, A, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        assertOk(savePeriod(cookie, B, "2026-11", "2026-11-01", "2026-11-30", lineOf(2000)));
        seedSettledApply(9301, "SA-2611-UNPA", 9101, "欠款供应商甲", 9111, "2026-11", "400");
        seedSettledApply(9302, "SA-2611-UNPB", 9101, "欠款供应商甲", 9112, "2026-11", "300");
        seedSettledApply(9303, "SA-2611-UNPC", 9102, "欠款供应商乙", 9112, "2026-11", "200");
        assertOk(setOriginal(A, "revenue", "3000", "收入预算"));
        assertOk(setOriginal(B, "revenue", "4000", "收入预算"));
        jdbc.update("update prj_project set status = 2 where id = 9112");
        assertOk(confirmItem(B, "revenue", "收入已确认"));
        assertOk(confirmItem(B, "supplier_cost", "成本已确认"));
        assertOk(confirmItem(B, "other_expense", "无其他费用"));
    }

    @AfterEach
    void cleanOverride() {
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.field_acl_override.ledger_unp_scope'");
    }

    @Test
    void scopedRoleSeesOnlyOwnProjectActualUnpaidInSupplierDimension() {
        // pm 基线 data_scope=5 (mine): 只可见自己负责的 A 项目; 角色覆盖打开实际未付字段便于断言数值
        String scoped = baseSession("unp_scope", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) values "
                + "('sysadmin.field_acl_override.ledger_unp_scope', 0, "
                + "'{\"fields\":{\"operatingAnalysis.supplierActualUnpaid\":\"VISIBLE\"}}'::jsonb) "
                + "on conflict (biz_object, biz_id) do update set data = excluded.data");
        List<Map<String, Object>> rows = analysisRows(scoped,
                "view=supplierSpend&dimension=supplier&month=2026-11");
        assertThat(rows).extracting(r -> r.get("dimKey")).containsExactly("S-9101");
        assertThat(metricsOf(rows.get(0), "current"))
                .containsEntry("supplierActualUnpaid", "400.00");
    }

    @Test
    void earlierMonthPartialPaidBillUnpaidFollowsFiltersAndVisibility() {
        // 跨可见 A + 不可见 B 的在用部分付款结算单: 挂 400 + 300, 已付 30, 余 670
        insertLedgerBill(9501, "SB-2611-UNP", 9101, "欠款供应商甲", "2026-11", "700", 2,
                "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        insertBillApply(9501, 9302);
        insertLedgerBillPayment(9501, "2026-11-20", "30", "首笔", null);
        jdbc.update("update settle_bill set paid_amount = 30 where id = 9501");
        // 2026-12 当月无新发生: 此前月份欠款不归零 (670 + B 未成单 200 = 870)
        assertThat(summaryOf(cookie, "month=2026-12"))
                .containsEntry("supplierActualUnpaid", "870.00");
        assertThat(summaryOf(cookie, "month=2026-12&customer=" + CUST_B))
                .containsEntry("supplierActualUnpaid", "870.00");
        assertThat(summaryOf(cookie, "month=2026-12&industry=审核"))
                .containsEntry("supplierActualUnpaid", "870.00");
        assertThat(summaryOf(cookie, "month=2026-12&owner=" + BIZ_B))
                .containsEntry("supplierActualUnpaid", "870.00");
        // 项目范围用户仅见 A: 整张单挂 A 命中即整单保留 670; 不可见 B 的未成单 200 不计
        String scoped = baseSession("unp_scope", PM_NICK, "pm", "[\"act:project.tab.pm\"]", 5);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) values "
                + "('sysadmin.field_acl_override.ledger_unp_scope', 0, "
                + "'{\"fields\":{\"operatingAnalysis.supplierActualUnpaid\":\"VISIBLE\"}}'::jsonb) "
                + "on conflict (biz_object, biz_id) do update set data = excluded.data");
        List<Map<String, Object>> rows = analysisRows(scoped,
                "view=supplierSpend&dimension=supplier&month=2026-12");
        assertThat(rows).extracting(r -> r.get("dimKey")).containsExactly("S-9101");
        assertThat(metricsOf(rows.get(0), "current"))
                .containsEntry("supplierActualUnpaid", "670.00");
        assertThat(analysisRows(scoped,
                "view=supplierSpend&dimension=supplier&month=2026-12&customer=" + CUST_B)).isEmpty();
    }

    @Test
    void fullScopeActualUnpaidFollowsProjectCustomerIndustryOwnerAndAccountingStateFilters() {
        assertThat(summaryOf(cookie, "month=2026-11")).containsEntry("supplierActualUnpaid", "900.00");
        assertThat(summaryOf(cookie, "month=2026-11&project=" + A))
                .containsEntry("supplierActualUnpaid", "400.00");
        assertThat(summaryOf(cookie, "month=2026-11&project=" + B))
                .containsEntry("supplierActualUnpaid", "500.00");
        assertThat(summaryOf(cookie, "month=2026-11&customer=" + CUST_B))
                .containsEntry("supplierActualUnpaid", "500.00");
        assertThat(summaryOf(cookie, "month=2026-11&industry=审核"))
                .containsEntry("supplierActualUnpaid", "500.00");
        assertThat(summaryOf(cookie, "month=2026-11&owner=" + BIZ_B))
                .containsEntry("supplierActualUnpaid", "500.00");
        assertThat(summaryOf(cookie, "month=2026-11&accountingState=running"))
                .containsEntry("supplierActualUnpaid", "400.00");
        assertThat(summaryOf(cookie, "month=2026-11&accountingState=completed"))
                .containsEntry("supplierActualUnpaid", "500.00");

        List<Map<String, Object>> aRows = analysisRows(cookie,
                "view=supplierSpend&dimension=supplier&month=2026-11&project=" + A);
        assertThat(aRows).extracting(r -> r.get("dimKey")).containsExactly("S-9101");
        assertThat(metricsOf(aRows.get(0), "current"))
                .containsEntry("supplierActualUnpaid", "400.00");
        List<Map<String, Object>> bRows = analysisRows(cookie,
                "view=supplierSpend&dimension=supplier&month=2026-11&project=" + B);
        assertThat(bRows).extracting(r -> r.get("dimKey")).containsExactlyInAnyOrder("S-9101", "S-9102");
        Map<String, Object> bSup9102 = bRows.stream()
                .filter(r -> "S-9102".equals(r.get("dimKey"))).findFirst().orElseThrow();
        assertThat(metricsOf(bSup9102, "current"))
                .containsEntry("supplierActualUnpaid", "200.00");
    }
}
