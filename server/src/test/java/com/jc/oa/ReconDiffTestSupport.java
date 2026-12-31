package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 逐票结算开票差异核对集成测试夹具 (ticket 07): 复用客户结算期夹具 (客户/项目/计价行/结算期保存),
 * 并清理 AR 发票+关联表与对账差异表; 提供发票开票/关联/解除关联/更正与差异读写会话帮助器。
 */
@SuppressWarnings("unchecked")
abstract class ReconDiffTestSupport extends SettleCustomerPeriodTestSupport {

    protected static final String DIFFS_URL = "/api/reconInvoiceDiffs";
    protected static final String EXPLAIN_URL = "/api/reconcile/diff-explain";
    protected static final String CONFIRM_URL = "/api/reconcile/diff-confirm";
    protected static final String RECHECK_URL = "/api/reconcile/diff-recheck";
    protected static final String LAUNCH_URL = "/api/ar/invoice-launch";
    protected static final String LINK_URL = "/api/ar/invoice-link";
    protected static final String UNLINK_URL = "/api/ar/invoice-unlink";
    protected static final String UPDATE_URL = "/api/ar/invoice-update";
    protected static final String PAY_URL = "/api/ar/confirm-pay";

    protected static final String BIZ_NICK_ROLE = "对账商务甲";
    protected static final String FIN_NICK_ROLE = "对账财务乙";
    protected static final String BUSINESS_ROLE_POINTS = "[\"act:reconcile.explain\",\"act:project.tab.biz\"]";
    protected static final String FINANCE_ROLE_POINTS =
            "[\"act:reconcile.explain\",\"act:reconcile.confirm\",\"act:project.tab.all\"]";

    @BeforeEach
    void cleanReconFixtures() {
        cleanTables("recon_invoice_diff_event", "recon_invoice_diff",
                "fin_receivable_receipt", "fin_receivable_receipt_batch",
                "fin_ar_log", "fin_ar_dunning", "fin_invoice_log", "fin_invoice_settle_link",
                "fin_receivable", "fin_invoice");
        jdbc.update("delete from cus_customer where id between 9100 and 9199");
        resetSequence("recon_invoice_diff");
        resetSequence("recon_invoice_diff_event");
        resetSequence("fin_invoice");
        resetSequence("fin_receivable");
        resetSequence("fin_invoice_settle_link");
        jdbc.execute("select setval(pg_get_serial_sequence('cus_customer','id'), "
                + "greatest((select coalesce(max(id), 0) from cus_customer where id < 91880000), 1))");
    }

    /** 单行项目 (ar=1, 数量即金额) + 指定客户; 商务负责人名单与项目可见成员含 bizNick */
    protected void reconProject(long projectId, String code, String name, long customerId,
            String bizNick, String memberNick) {
        oneLineProject(projectId, code, name);
        insertReconCustomer(customerId, name + "客户");
        jdbc.update("update prj_project set customer_id = ?, biz_owners = jsonb_build_array(?, ?), "
                        + "biz_owner = ?, members = jsonb_build_array(?) where id = ?",
                customerId, BIZ_NICK, bizNick, bizNick, memberNick, projectId);
    }

    protected void insertReconCustomer(long id, String name) {
        jdbc.update("""
                insert into cus_customer (id, name, short_name, code, status, biz_owners, biz_owner,
                    created_by, created_at, updated_at)
                OVERRIDING SYSTEM VALUE values (?, ?, ?, ?, 0, '管理员', '管理员', ?, now(), now())
                on conflict (id) do nothing
                """, id, name, name, "RCN-C" + id, smokeUserId);
    }

    /** 保存/更正一笔客户结算期 (单行 qty), 返回清算期 id */
    protected Long savePeriodQty(String session, String code, String month, String startOn,
            String endOn, Object qty) {
        return savePeriodQty(session, code, month, startOn, endOn, qty, null, null);
    }

    protected Long savePeriodQty(String session, String code, String month, String startOn,
            String endOn, Object qty, Long recordId, String reason) {
        String body = savePeriod(session, code, month, startOn, endOn, lineOf(qty), recordId, null, reason);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Map<String, Object> view = dataOf(body);
        List<Map<String, Object>> periods = periodsOf(view);
        return idOf(periodByStart(periods, startOn));
    }

    protected static Map<String, Object> periodOfQty(Map<String, Object> view, String startOn) {
        return periodByStart(periodsOf(view), startOn);
    }

    /** 开票 (可带关联结算期), 返回 data.inv 行 */
    protected Map<String, Object> launchInvoice(String session, long customerId, String projCode,
            String invoiceNo, String issuedOn, String amount, List<String> settleIds) {
        String body = postAs(session, LAUNCH_URL,
                launchBody(customerId, projCode, invoiceNo, issuedOn, amount, settleIds));
        assertThat(code(body)).as(body).isEqualTo("OK");
        return JsonPath.parse(body).read("$.data.inv");
    }

    protected static Map<String, Object> launchBody(long customerId, String projCode, String invoiceNo,
            String issuedOn, String amount, List<String> settleIds) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("customer", String.valueOf(customerId));
        body.put("proj", projCode);
        body.put("invoiceNo", invoiceNo);
        body.put("issuedOn", issuedOn);
        body.put("type", "专票");
        body.put("tax", "6%");
        body.put("deduct", "全额抵扣");
        body.put("amount", amount);
        body.put("buyerName", "购方公司");
        body.put("buyerTaxId", "91110000MA0000001A");
        body.put("sellerName", "开票主体有限公司");
        body.put("sellerTaxId", "91110000MA0000002B");
        if (settleIds != null && !settleIds.isEmpty()) {
            body.put("settleIds", settleIds);
        }
        return body;
    }

    protected String linkInvoice(String session, Object invoiceId, List<String> settleIds) {
        return postAs(session, LINK_URL, Map.of("id", String.valueOf(invoiceId), "settleIds", settleIds));
    }

    protected String unlinkInvoice(String session, Object invoiceId, List<String> settleIds) {
        return unlinkInvoice(session, invoiceId, settleIds, "解除结算关联测试");
    }

    protected String unlinkInvoice(String session, Object invoiceId, List<String> settleIds,
            String reason) {
        return postAs(session, UNLINK_URL,
                Map.of("id", String.valueOf(invoiceId), "settleIds", settleIds, "reason", reason));
    }

    protected String updateInvoice(String session, Map<String, Object> body) {
        return postAs(session, UPDATE_URL, body);
    }

    protected String confirmPay(String session, String receivableCode, String receivedOn) {
        return postAs(session, PAY_URL, Map.of("id", receivableCode, "receivedOn", receivedOn));
    }

    protected List<Map<String, Object>> diffRows(String session, String query) {
        String body = getAs(session, DIFFS_URL + (query == null || query.isEmpty() ? "" : "?" + query));
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? null : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> diffRow(String session, Object invoiceId) {
        String body = getAs(session, DIFFS_URL + "?invoice=" + invoiceId);
        assertThat(code(body)).as(body).isEqualTo("OK");
        List<Map<String, Object>> rows = JsonPath.parse(body).read("$.data.rows", List.class);
        assertThat(rows).as("发票 " + invoiceId + " 缺对账差异行").hasSize(1);
        return rows.get(0);
    }

    protected String explain(String session, Object invoiceId, String note) {
        return postAs(session, EXPLAIN_URL, Map.of("invoiceId", String.valueOf(invoiceId), "note", note));
    }

    protected String confirmDiff(String session, Object invoiceId, Object basisVersion, String reason,
            String conclusion) {
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("invoiceId", String.valueOf(invoiceId));
        body.put("basisVersion", basisVersion);
        body.put("reason", reason);
        if (conclusion != null) {
            body.put("conclusion", conclusion);
        }
        return postAs(session, CONFIRM_URL, body);
    }

    protected String recheck(String session, Object invoiceId) {
        return postAs(session, RECHECK_URL, Map.of("invoiceId", String.valueOf(invoiceId)));
    }

    /** 建/复用测试账号并绑定独立角色 (dataScope: 1=all, 5=mine), 返回会话 */
    protected String reconRole(String username, String nickname, String roleKey, String base,
            int dataScope, String pointsJson) {
        Long uid = ensureUser(username, nickname, PW);
        jdbc.update("delete from sys_user_role where user_id = ?", uid);
        jdbc.update("delete from sys_field_data where biz_object = 'sysadmin.role' and biz_id in "
                + "(select id from sys_role where role_key = ?)", roleKey);
        jdbc.update("delete from sys_role where role_key = ?", roleKey);
        jdbc.update("insert into sys_role (name, role_key, order_num, data_scope, status, is_preset) "
                + "values (?, ?, 991, ?, 0, false)", roleKey, roleKey, dataScope);
        jdbc.update("insert into sys_field_data (biz_object, biz_id, data) select 'sysadmin.role', id, "
                + "?::jsonb from sys_role where role_key = ?",
                String.format("{\"base\":\"%s\",\"points\":%s}", base, pointsJson), roleKey);
        jdbc.update("insert into sys_user_role (user_id, role_id) select ?, id from sys_role "
                + "where role_key = ?", uid, roleKey);
        return loginSession(username, PW);
    }

    protected int countRows(String sql, Object... args) {
        Integer n = jdbc.queryForObject(sql, Integer.class, args);
        return n == null ? 0 : n;
    }
}
