package com.jc.oa;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 结算锁定客户集成测试夹具 (ticket 03): 结算供应商桩 + 项目创建/公开结算入口请求体。
 * 结算锁定用例项目统一以 PEB03- 命名, 例前例后清本域遗留行防串例。
 */
abstract class ProjectSettlementLockSupport extends ProjectCustomerLockSupport {

    protected static final long SUP_ID = 9598L;
    protected static final String SUP_NAME = "结算锁定供应商9598";
    protected static final String PAYER = "镇江嘉创";

    @BeforeEach
    void prepareSettlementFixtures() {
        cleanupSettlementFixtures();
        ensureUser("pcl_linchuan_owner", "林川", "PclOwner123");
        insertSettlementSupplier();
    }

    @AfterEach
    void dropSettlementFixtures() {
        cleanupSettlementFixtures();
    }

    private void cleanupSettlementFixtures() {
        String projects = "select id from prj_project where name like 'PEB03-%'";
        jdbc.update("delete from sys_field_data where biz_object = 'settle_apply_line' and biz_id in "
                + "(select l.id from settle_apply_line l join settle_apply a on a.id = l.apply_id "
                + "where a.project_id in (" + projects + "))");
        jdbc.update("delete from settle_apply_step where apply_id in "
                + "(select id from settle_apply where project_id in (" + projects + "))");
        jdbc.update("delete from settle_apply_line where apply_id in "
                + "(select id from settle_apply where project_id in (" + projects + "))");
        jdbc.update("delete from settle_apply where project_id in (" + projects + ")");
        jdbc.update("delete from settle_customer_line where customer_id in "
                + "(select id from settle_customer where project_id in (" + projects + "))");
        jdbc.update("delete from settle_customer where project_id in (" + projects + ")");
        jdbc.update("delete from settle_project_cycle where project_id in (" + projects + ")");
        jdbc.update("delete from settle_customer_finance_grant where project_id in (" + projects + ")");
        jdbc.update("delete from pricing_history where project_id in (" + projects + ")");
        jdbc.update("delete from biz_trail_record where project_code in "
                + "(select code from prj_project where name like 'PEB03-%')");
        jdbc.update("delete from prj_customer_lock where project_id in (" + projects + ")");
        jdbc.update("delete from prj_customer_lock_gap where project_id in (" + projects + ")");
        jdbc.update("delete from sup_bank_account where supplier_id = ? or id = ?", SUP_ID, SUP_ID);
        jdbc.update("delete from sup_contact where supplier_id = ? or id = ?", SUP_ID, SUP_ID);
        jdbc.update("delete from sup_supplier where id = ?", SUP_ID);
        jdbc.update("delete from sys_user where username = ?", "s" + SUP_ID);
        jdbc.update("delete from sys_field_data where biz_object = 'supplier' and biz_id = ?", SUP_ID);
    }

    private void insertSettlementSupplier() {
        jdbc.update("""
                insert into sup_supplier (id, name, team_type, overseas, category, register_address,
                    registered_capital, founded_on, revenue_share_pct, vat_rate,
                    special_invoice, coop_agreement, agreement_no, agreement_signed_on,
                    person_id_type, person_id_no, person_id_expiry, status, created_at)
                OVERRIDING SYSTEM VALUE
                values (?, ?, 1, false, '标注团队', '桩地址', 0, DATE '2020-01-01',
                    10, 6, true, true, ?, DATE '2025-01-01', '身份证', ?, DATE '2030-01-01', 0, now())
                """, SUP_ID, SUP_NAME, "HT-" + SUP_ID, "IDNO" + SUP_ID);
        jdbc.update("""
                insert into sup_contact (id, supplier_id, name, phone, contact_role, is_main, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '锁定供应商对接人', '13800009598', 1, true, now())
                """, SUP_ID, SUP_ID);
        jdbc.update("""
                insert into sup_bank_account (id, supplier_id, bank_name, branch_no, account_no_enc,
                    account_name, is_default, created_at)
                OVERRIDING SYSTEM VALUE values (?, ?, '工商银行桩分行', '0000', '4402****9598',
                    ?, true, now())
                """, SUP_ID, SUP_ID, SUP_NAME);
        SettlePortalFixture.grantPortal(jdbc, passwordEncoder, SUP_ID, "锁定供应商9598");
    }

    /** 建一个可提交结算的轻量项目 (平铺客户计价 + 供应商执行计价组合行) */
    protected String createSettleProject(String tag) {
        String name = "PEB03-" + tag + "-" + sfx;
        String created = createFlat(name, List.of(row("语音转写", "条", null, 10, 100, 1, null,
                List.of(detail(stage, "语音转写", "条", 3, 0)))));
        assertThat(read(created, "$.code", String.class)).as(created).isEqualTo("OK");
        String code = read(created, "$.data.id", String.class);
        jdbc.update("insert into prj_pricing (project_id, supplier_id, data_type, unit, stage) "
                + "values (?, ?, '语音转写', '条', '')", pidOf(code), SUP_ID);
        return code;
    }

    protected Map<String, Object> settleCreateBody(String projectCode, boolean draft) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("proj", projectCode);
        body.put("sup", String.format("S-%04d", SUP_ID));
        body.put("month", "2026-11");
        body.put("payMonth", "2026-12");
        body.put("payer", PAYER);
        body.put("way", "月末全付");
        body.put("note", "结算锁定测试");
        body.put("asDraft", draft);
        body.put("lines", List.of(Map.of("type", "语音转写", "unit", "条", "qty", 10,
                "price", 2, "amount", "", "bonus", 0, "note", "")));
        return body;
    }

    protected String supplierCreate(String projectCode, boolean draft) {
        return post("/api/settle/create", settleCreateBody(projectCode, draft));
    }

    protected String applyCodeOf(String createResponse) {
        return read(createResponse, "$.data.id", String.class);
    }

    protected Map<String, Object> customerSaveBody(String projectCode, String month, String startOn,
            String endOn, String mode, Object amountOrQty) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("project", projectCode);
        body.put("attributionMonth", month);
        body.put("startOn", startOn);
        body.put("endOn", endOn);
        if ("gross".equals(mode)) {
            body.put("mode", "gross");
            body.put("grossTotal", amountOrQty);
        } else {
            body.put("mode", "detail");
            long cpId = jdbc.queryForObject("select id from prj_customer_pricing where project_id = ? "
                    + "and deleted = false order by id limit 1", Long.class, pidOf(projectCode));
            body.put("lines", List.of(Map.of("customerPricingId", String.valueOf(cpId),
                    "qty", amountOrQty)));
        }
        return body;
    }

    protected String customerSaveDetail(String projectCode, String month, String startOn,
            String endOn, Object qty) {
        return post("/api/settle/customer-save",
                customerSaveBody(projectCode, month, startOn, endOn, "detail", qty));
    }

    protected String customerSaveGross(String projectCode, String month, String startOn,
            String endOn, Object grossTotal) {
        return post("/api/settle/customer-save",
                customerSaveBody(projectCode, month, startOn, endOn, "gross", grossTotal));
    }

    protected String saveProjectCycle(String projectCode, String type) {
        return post("/api/settle/customer-cycle-save",
                Map.of("project", projectCode, "type", type));
    }

    protected int factCount(String code, String lockType) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock f "
                + "join prj_project p on p.id = f.project_id where p.code = ? and f.lock_type = ?",
                Integer.class, code, lockType);
    }

    protected int gapCount(String code, String gapType) {
        return jdbc.queryForObject("select count(*) from prj_customer_lock_gap g "
                + "join prj_project p on p.id = g.project_id where p.code = ? and g.gap_type = ?",
                Integer.class, code, gapType);
    }
}
