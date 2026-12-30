package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 项目月度对账台账跨月单侧业务行归属三级取值验收 (reconcile review fix):
 * 当月快照 → 同项目历史最近一期快照 (早于最早一期取最早一期) → 无历史结算回落主档客户 (负责人/行业/标签待核实);
 * 先开票/纯执行项目客户可筛可汇总, 看板汇总与导出一致不拆空客户分组.
 */
@SuppressWarnings("unchecked")
class ReconcileLedgerInheritanceTest extends ReconcileLedgerTestSupport {

    @BeforeEach
    void seedSuppliers() {
        insertSup(9101, "台账供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        bizCookie();
    }

    @Test
    void monthWithoutSettlementHeaderFallsBackMasterCustomerAndMarksHistoricalFieldsPending() {
        ledgerProject(9113, "PRJ-NOHDR", "无头项目", BIZ_NICK, "1", "[\"长期\"]", "数据标注");
        jdbc.update("update cus_customer set name = '无头客户', short_name = '无头', "
                + "industry = '数据标注' where id = 91880001");
        launchInvoice(cookie, "PRJ-NOHDR", "INV-NOHDR", "2026-11-15", "106.00", "100.00", "6.00",
                "开票主体甲", "TAX-甲");
        ledgerProject(9115, "PRJ-NOHDR2", "纯执行项目", BIZ_NICK);
        insertApply(9321, "SA-2611-NOHDR", 9101, "台账供应商甲", 9115, "2026-11", 5, 1,
                "镇江嘉创", 3, "50");
        insertLine(9321, "语音转写", "条", "1", "50", "50", "0");
        insertLedgerBill(9521, "SB-2611-NOHDR", 9101, "台账供应商甲", "2026-11", "50", 2,
                "镇江嘉创", 1);
        insertBillApply(9521, 9321);

        Map<String, Object> row = ledgerRow(cookie, "?month=2026-11", "PRJ-NOHDR", "2026-11");
        assertThat(row).containsEntry("projectName", "无头项目")
                .containsEntry("ourInvoiced", "106.00").containsEntry("customerSettled", false)
                .containsEntry("customerSettlementState", "未结算").containsEntry("projectReceivable", null)
                .containsEntry("customer", CUSTOMER_ID).containsEntry("customerName", "无头客户")
                .containsEntry("customerShort", "无头").containsEntry("owner", "")
                .containsEntry("industry", "").containsEntry("metadataSource", "MASTER")
                .containsEntry("needsVerify", true);
        assertThat((List<String>) row.get("tags")).isEmpty();
        assertThat((List<String>) row.get("owners")).isEmpty();
        assertThat((List<String>) row.get("pendingVerify"))
                .contains("owner", "industry", "tags").doesNotContain("customer");
        Map<String, Object> exec = ledgerRow(cookie, "?month=2026-11", "PRJ-NOHDR2", "2026-11");
        assertThat(exec).containsEntry("customer", CUSTOMER_ID)
                .containsEntry("customerName", "无头客户").containsEntry("supplierPayable", "50.00")
                .containsEntry("owner", "");
        assertThat((List<String>) exec.get("pendingVerify"))
                .contains("owner", "industry", "tags").doesNotContain("customer");
        List<Map<String, Object>> filtered = ledgerRows(cookie, "?month=2026-11&customer=无头客户");
        assertThat(filtered).extracting(r -> r.get("proj"))
                .contains("PRJ-NOHDR", "PRJ-NOHDR2");
    }

    @Test
    void crossMonthSingleSideRowInheritsHistoricalSnapshotAndFiltersByCustomer() {
        ledgerProject(9114, "PRJ-INH", "继承项目", "旧商务", "1", "[\"长期\",\"重点\"]", "数据标注");
        jdbc.update("update cus_customer set name = '继承客户', short_name = '继承', "
                + "industry = '数据标注' where id = 91880001");
        launchInvoice(cookie, "PRJ-INH", "INV-INH-EARLY", "2026-10-15", "10.60", "10.00", "0.60",
                "开票主体甲", "TAX-甲");
        savePeriod(cookie, "PRJ-INH", "2026-11", "2026-11-01", "2026-11-30", lineOf(100));
        insertApply(9311, "SA-2611-INH", 9101, "台账供应商甲", 9114, "2026-11", 5, 1,
                "镇江嘉创", 3, "80");
        insertLine(9311, "语音转写", "条", "1", "80", "80", "0");
        insertLedgerBill(9511, "SB-2611-INH", 9101, "台账供应商甲", "2026-11", "80", 2,
                "镇江嘉创", 1);
        insertBillApply(9511, 9311);
        assertThat(code(registerPayment(cookie, "SB-2611-INH", "2026-12-10", 80))).isEqualTo("OK");
        jdbc.update("update cus_customer set name = '改后客户', short_name = '改后', "
                + "industry = '改后行业' where id = 91880001");
        jdbc.update("update prj_project set tags = '[\"新标签\"]'::jsonb, biz_owner = '新商务', "
                + "biz_owners = '[\"新商务\"]'::jsonb where id = 9114");

        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12", "PRJ-INH", "2026-12");
        assertThat(dec).containsEntry("customerName", "继承客户")
                .containsEntry("customerShort", "继承").containsEntry("industry", "数据标注")
                .containsEntry("owner", "旧商务").containsEntry("metadataSource", "SNAPSHOT")
                .containsEntry("needsVerify", false).containsEntry("supplierPaid", "80.00");
        assertThat((List<String>) dec.get("tags")).containsExactly("长期", "重点");
        List<Map<String, Object>> filtered = ledgerRows(cookie,
                "?from=2026-11&to=2026-12&customer=继承客户");
        assertThat(filtered).extracting(r -> r.get("month") + "|" + r.get("proj"))
                .contains("2026-11|PRJ-INH", "2026-12|PRJ-INH");
        // 早于最早结算月的先开票月份取最早一期结算快照
        Map<String, Object> early = ledgerRow(cookie, "?month=2026-10", "PRJ-INH", "2026-10");
        assertThat(early).containsEntry("customerName", "继承客户").containsEntry("owner", "旧商务")
                .containsEntry("metadataSource", "SNAPSHOT").containsEntry("ourInvoiced", "10.60");
    }

    @Test
    void receiptOnlyLaterMonthInheritsPreviousSnapshot() {
        ledgerProject(9116, "PRJ-RC", "回款项目", "旧商务", "1", "[\"长期\"]", "数据标注");
        jdbc.update("update cus_customer set name = '回款客户', short_name = '回款', "
                + "industry = '数据标注' where id = 91880001");
        savePeriod(cookie, "PRJ-RC", "2026-11", "2026-11-01", "2026-11-30", lineOf(100));
        Map<String, Object> launched = launchInvoice(cookie, "PRJ-RC", "INV-RC", "2026-11-15",
                "106.00", "100.00", "6.00", "开票主体甲", "TAX-甲");
        confirmPay(cookie, String.valueOf(((Map<?, ?>) launched.get("ar")).get("id")), "2026-12-05");
        jdbc.update("update cus_customer set name = '改名客户', short_name = '改名' "
                + "where id = 91880001");
        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12", "PRJ-RC", "2026-12");
        assertThat(dec).containsEntry("customerName", "回款客户")
                .containsEntry("customerReceived", "106.00").containsEntry("owner", "旧商务")
                .containsEntry("metadataSource", "SNAPSHOT").containsEntry("needsVerify", false);
    }

    @Test
    void inheritedSnapshotKeepsOnlyItsOwnMissingPendingFields() {
        ledgerProject(9117, "PRJ-MISS", "缺负责人项目", BIZ_NICK);
        jdbc.update("""
                insert into settle_customer (project_id, period, start_on, end_on, amount_total,
                    snapshot_customer_id, snapshot_customer_name, snapshot_customer_short,
                    snapshot_project_code, snapshot_project_name, snapshot_industry, snapshot_tags,
                    snapshot_owner, snapshot_owners, snapshot_pm, source)
                values (9117, '2026-11', '2026-11-01', '2026-11-30', 50, 91880001,
                    '快照客户', '快照简称', 'PRJ-MISS', '缺负责人项目', '快照行业',
                    '["快照标签"]'::jsonb, '', '[]'::jsonb, '快照PM', 'CURRENT')
                """);
        launchInvoice(cookie, "PRJ-MISS", "INV-MISS", "2026-12-10", "53.00", "50.00", "3.00",
                "开票主体甲", "TAX-甲");
        Map<String, Object> dec = ledgerRow(cookie, "?month=2026-12", "PRJ-MISS", "2026-12");
        assertThat(dec).containsEntry("customerName", "快照客户").containsEntry("industry", "快照行业")
                .containsEntry("owner", "").containsEntry("metadataSource", "SNAPSHOT")
                .containsEntry("needsVerify", true);
        assertThat((List<String>) dec.get("tags")).containsExactly("快照标签");
        assertThat((List<String>) dec.get("pendingVerify"))
                .contains("owner").doesNotContain("customer", "industry", "tags");
    }
}
