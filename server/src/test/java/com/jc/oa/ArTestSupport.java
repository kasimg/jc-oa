package com.jc.oa;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * AR 域集成测试公共夹具 (D-ar) —— 照 ReimTestSupport 模式: 真 HTTP + Session Cookie,
 * 冒烟账号不碰 admin 口令; checkstyle 300 行上限倒逼用例拆类 (读/状态机/错误码 三面)。
 * 显式 id 造数用 9100+ 段, @BeforeEach 清 ar 域表 + 桩段 + 复位 identity 序列
 * (他域测试显式 id 插桩不推进序列, 不复位则首个 insert 撞主键 → reim/sup 同款坑)。
 */
public abstract class ArTestSupport extends OaIntegrationTest {

    protected static final String SMOKE_USER = "ar_smoke";
    protected static final String SMOKE_NAME = "收款开票冒烟账号";
    protected static final String SMOKE_PASSWORD = "ArSmoke123";

    @Autowired
    protected JdbcTemplate jdbc;

    protected Long smokeUserId;

    @BeforeEach
    void establishSmokeSession() {
        // 先子表后主表清本域 + 跨域留痕 + 附件载体 (settleFiles 走 sys_field_data)
        cleanTables("recon_invoice_diff_event", "recon_invoice_diff",
                "fin_receivable_receipt", "fin_receivable_receipt_batch",
                "fin_ar_log", "fin_ar_dunning", "fin_invoice_log",
                "fin_cust_map_log", "fin_invoice_settle_link", "fin_receivable", "fin_invoice",
                "fin_cust_map", "prj_change_log", "biz_trail_record");
        jdbc.update("delete from sys_field_data where biz_object = 'fin_receivable'");
        jdbc.update("delete from cus_customer where id between 9100 and 9199");
        jdbc.update("delete from prj_project where id between 9100 and 9199");
        // 复位 identity 序列到 max(id) (显式 id 桩防撞)
        resetSequence("fin_receivable");
        resetSequence("fin_receivable_receipt");
        resetSequence("fin_receivable_receipt_batch");
        resetSequence("fin_invoice");
        resetSequence("fin_ar_log");
        resetSequence("fin_ar_dunning");
        resetSequence("fin_cust_map");
        resetSequence("fin_cust_map_log");
        resetSequence("fin_invoice_log");
        resetSequence("fin_invoice_settle_link");
        resetSequence("biz_trail_record");
        resetSequence("sys_field_data");
        resetSequence("recon_invoice_diff");
        resetSequence("recon_invoice_diff_event");
        resetSequence("prj_project");
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), "
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
        smokeUserId = ensureUser(SMOKE_USER, SMOKE_NAME, SMOKE_PASSWORD);
        grantAdminRole(SMOKE_USER);
        authSession(SMOKE_USER, SMOKE_PASSWORD);
    }

    /** 读端点按键取行 (B9b 端点轨唯一轨; 整键不发 = null) */
    protected Object rows(String key) {
        return TestTableReader.rows(rest, cookieHeader(cookie), key);
    }

    /** tables.receivables 里按单号取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> arRow(String code) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("receivables");
        return rows.stream().filter(r -> code.equals(r.get("id"))).findFirst().orElseThrow();
    }

    /** tables.invoices 里按发票号取行, 缺行即失败 */
    @SuppressWarnings("unchecked")
    protected Map<String, Object> invRow(String no) {
        List<Map<String, Object>> rows = (List<Map<String, Object>>) rows("invoices");
        return rows.stream().filter(r -> no.equals(r.get("no"))).findFirst().orElseThrow();
    }

    /** 直插客户桩 (9100+ 段; uk name 全表唯一, id 段独占 + @BeforeEach 清段保幂等) */
    protected long insertCust(long id, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, 0, '管理员', '管理员', ?, now(), now())
                on conflict do nothing
                """, id, name, "AR-C" + id, smokeUserId);
        return id;
    }

    /** 直插项目桩 (status 对齐 V10 值域; on conflict 不带目标 → 同 id 重放不炸;
     *  V178 负责人闸/客户必填: customerId 空挂 9199 兜底客户) */
    protected long insertProject(long id, String code, String name, int status, Long customerId) {
        jdbc.update("""
                insert into cus_customer (id, name, code, status, biz_owners, biz_owner)
                OVERRIDING SYSTEM VALUE values (9199, 'AR兜底客户', 'AR-C9199', 0, '管理员', '管理员')
                on conflict (id) do nothing
                """);
        long cust = customerId != null ? customerId : 9199L;
        jdbc.update("""
                insert into prj_project (id, code, name, start_on, status, customer_id, pm, pms, biz_owners, biz_owner, created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, DATE '2026-08-01', ?, ?, '管理员', '["管理员"]'::jsonb, '["管理员"]'::jsonb, '管理员', ?, now(), now())
                on conflict do nothing
                """, id, code, name, status, cust, smokeUserId);
        return id;
    }

    /** 直插应收桩 (code uk; due/got 传 null 即整理中常用态) */
    protected long insertReceivable(long id, String code, long custId, String custName,
            Long projId, String amount, int status, String due, String got, String invoiceNo) {
        jdbc.update("""
                insert into fin_receivable (id, code, customer_id, customer_name, project_id,
                    project_name, invoice_no, amount, status, due_on, received_on)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, ?, ?, ?, ?, ?::numeric, ?, ?::date, ?::date)
                """, id, code, custId, custName, projId, projId == null ? null : "桩项目",
                invoiceNo, amount, status, due, got);
        return id;
    }

    /** 直插发票桩 (tax 存小数; direction 1 销项 2 进项) */
    protected long insertInvoice(long id, String no, int dir, String date, String amount,
            String taxRate, int deduct, int pay, Long custId, Long projId, Long supId) {
        jdbc.update("""
                insert into fin_invoice (id, invoice_no, direction, invoice_type, issued_on,
                    amount_incl, tax_rate, deduct_type, pay_state, customer_id, project_id, supplier_id)
                OVERRIDING SYSTEM VALUE
                values (?, ?, ?, '专票', ?::date, ?::numeric, ?::numeric, ?, ?, ?, ?, ?)
                """, id, no, dir, date, amount, taxRate, deduct, pay, custId, projId, supId);
        return id;
    }

    /** 直插映射桩 */
    protected long insertCustMap(long id, String pdf, long custId, String custName) {
        jdbc.update("""
                insert into fin_cust_map (id, pdf_name, customer_id, customer_name)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?)
                """, id, pdf, custId, custName);
        return id;
    }

    /** 直插应收留痕 (created_at 显式给值定序) */
    protected void insertArLog(long receivableId, String action, String detail, String who, String at) {
        jdbc.update("""
                insert into fin_ar_log (receivable_id, action, detail, operator_name, created_at)
                values (?, ?, ?, ?, ?::timestamptz)
                """, receivableId, action, detail, who, at);
    }

    /** 直插催收留痕 (method 1 电话 2 邮件 3 企微 4 上门) */
    protected void insertDunning(long receivableId, int method, String content, String who, String at) {
        jdbc.update("""
                insert into fin_ar_dunning (receivable_id, method, content, operator_name, created_at)
                values (?, ?, ?, ?, ?::timestamptz)
                """, receivableId, method, content, who, at);
    }
}
