package com.jc.oa;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jc.oa.ai.dto.AiKeyCreatedView;
import com.jc.oa.ai.service.AiKeyWriteService;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * AI 经营数据查询与敏感护栏集成测试夹具 (operating-accounts ticket 10):
 * 在经营总览/分析/预估/对账夹具上补个人密钥、AI Bearer 请求、经营数据落库与审计查询帮手。
 */
@SuppressWarnings("unchecked")
abstract class OperatingAiTestSupport extends OperatingTestSupport {

    protected static final String AI_OVERVIEW = "/api/ai/v1/operating/overview";
    protected static final String AI_SUMMARY = "/api/ai/v1/operating/summary";
    protected static final String AI_ANALYSIS = "/api/ai/v1/operating/analysis";
    protected static final String AI_FORECAST = "/api/ai/v1/operating/forecast";
    protected static final String AI_DETAIL = "/api/ai/v1/operating/detail";
    protected static final String AI_CONFIRM = "/api/ai/v1/operating/confirm";
    protected static final String PROJ = "PRJ-AI-OP";
    protected static final String PROJ_OTHER = "PRJ-AI-OTHER";
    protected static final String NAME = "AI经营项目";
    protected static final String CUSTOMER_FULL = "敏感客户全称";
    protected static final String CUSTOMER_SHORT = "敏感简称";
    private static final ObjectMapper JSON = new ObjectMapper();

    @Autowired
    protected AiKeyWriteService aiKeyWriteService;

    @BeforeEach
    @AfterEach
    void cleanAiTables() {
        cleanTables("ai_idempotency_key", "ai_audit_log", "ai_api_key");
    }

    protected record KeyMaterial(long userId, long id, String raw) {
    }

    /** 为已存在账号创建 90 天个人密钥 (服务层直建, 明文只此一次) */
    protected KeyMaterial keyFor(String username, String name) {
        Long uid = jdbc.queryForObject("select id from sys_user where username = ?", Long.class,
                username);
        AiKeyCreatedView created = aiKeyWriteService.create(uid, name, 90);
        return new KeyMaterial(uid, created.id(), created.key());
    }

    protected void revoke(KeyMaterial key) {
        aiKeyWriteService.revoke(key.userId(), key.id());
    }

    protected HttpHeaders bearerHeaders(String raw) {
        HttpHeaders headers = new HttpHeaders();
        headers.set("Authorization", "Bearer " + raw);
        headers.setContentType(MediaType.APPLICATION_JSON);
        return headers;
    }

    protected ResponseEntity<String> aiGet(String raw, String path) {
        return rest.exchange(path, HttpMethod.GET, new HttpEntity<>(bearerHeaders(raw)),
                String.class);
    }

    protected ResponseEntity<String> aiPost(String raw, String path, Object body) {
        return rest.exchange(path, HttpMethod.POST, new HttpEntity<>(body, bearerHeaders(raw)),
                String.class);
    }

    protected String aiGetOk(String raw, String path) {
        ResponseEntity<String> resp = aiGet(raw, path);
        assertThat(resp.getStatusCode().value()).as(path).isEqualTo(200);
        assertThat(code(resp.getBody())).as(resp.getBody()).isEqualTo("OK");
        return resp.getBody();
    }

    /** OA 读口与 AI 读口 data 节点逐字段同值 (含金额/范围/脱敏) */
    protected void assertParity(String session, String oaPath, String rawKey, String aiPath) {
        Map<String, Object> oa = dataOf(getAs(session, oaPath));
        Map<String, Object> ai = dataOf(aiGetOk(rawKey, aiPath));
        assertThat(ai).as("OA vs AI " + oaPath).isEqualTo(oa);
    }

    protected Map<String, Object> lastAudit() {
        return jdbc.queryForMap("select user_id, key_id, operation, params::text as params, "
                + "result_status, result_code, error_reason, biz_codes::text as biz_codes "
                + "from ai_audit_log order by id desc limit 1");
    }

    protected List<Map<String, Object>> auditsOf(String operation) {
        return jdbc.queryForList("select user_id, key_id, operation, params::text as params, "
                + "result_status, result_code, error_reason, biz_codes::text as biz_codes "
                + "from ai_audit_log where operation = ? order by id", operation);
    }

    protected List<Map<String, Object>> auditsAll() {
        return jdbc.queryForList("select user_id, key_id, operation, params::text as params, "
                + "result_status, result_code, error_reason, biz_codes::text as biz_codes "
                + "from ai_audit_log order by id");
    }

    protected static List<Object> jsonList(Object json) {
        try {
            JsonNode node = JSON.readTree(String.valueOf(json));
            return JSON.convertValue(node, List.class);
        } catch (Exception e) {
            throw new AssertionError("非法审计 JSON 数组: " + json, e);
        }
    }

    /** 经营主样例: 11 月客户结算 1000、供应商结算并实付 400、开票/回款 2000、全期预估与公共费用 */
    protected void seedOperatingFixture() {
        insertSup(9101, "经营供应商甲", "张三", "4402****9101");
        jdbc.update("update sup_contact set phone = '13800009101' where supplier_id = 9101");
        ledgerProjectAs(9111, PROJ, NAME, PM_NICK, BIZ_NICK, "1", "[\"长期\"]", "数据标注");
        jdbc.update("update cus_customer set name = ?, short_name = ? where id = 91880001",
                CUSTOMER_FULL, CUSTOMER_SHORT);
        assertOk(savePeriod(cookie, PROJ, "2026-11", "2026-11-01", "2026-11-30", lineOf(1000)));
        seedSupplierPaid();
        seedForecast();
        seedInvoiceAndReceipt();
        createPublicExpense();
    }

    private void seedSupplierPaid() {
        seedSettledApply(9301, "SA-2611-AIOP", 9101, "经营供应商甲", 9111, "2026-11", "400");
        insertLedgerBill(9501, "SB-2611-AIOP", 9101, "经营供应商甲", "2026-11", "400", 2,
                "镇江嘉创", 1);
        insertBillApply(9501, 9301);
        insertLedgerBillPayment(9501, "2026-11-20", "400", "全款", null);
        jdbc.update("update settle_bill set status = 3, paid_amount = 400, paid_at = now() "
                + "where id = 9501");
    }

    private void seedForecast() {
        assertOk(setOriginal(PROJ, "revenue", "3000", "收入预算"));
        assertOk(setOriginal(PROJ, "expense", "1000", "成本预算"));
        assertOk(adjustRemaining(PROJ, "revenue", "800", "剩余收入"));
        assertOk(adjustRemaining(PROJ, "expense", "200", "剩余成本"));
    }

    private void seedInvoiceAndReceipt() {
        Map<String, Object> inv = launchInvoice(cookie, PROJ, "INV-AI-1", "2026-11-10",
                "2000.00", "1886.79", "113.21", "开票主体甲", "TAX-A");
        confirmPay(cookie, String.valueOf(((Map<?, ?>) inv.get("ar")).get("id")), "2026-11-20");
    }

    private void createPublicExpense() {
        String fin = financeSession("op_ai_fin_seed");
        createExpense(fin, Map.of("kind", "public", "attributionMonth", "2026-11",
                "occurredOn", "2026-11-17", "amount", "2000", "remark", "总部公共费用"));
    }

    /** 账目快照 (各业务表计数与合计, 用于验证外部调用前后账目完全不变) */
    protected Map<String, Long> accountSnapshot() {
        Map<String, Long> out = new LinkedHashMap<>();
        out.put("settleCustomer", countOf("select count(*) from settle_customer "
                + "where deleted = false"));
        out.put("settleCustomerAmount", countOf("select coalesce(sum(amount_total),0)::bigint "
                + "from settle_customer where deleted = false"));
        out.put("settleCustomerLine", countOf("select count(*) from settle_customer_line "
                + "where deleted = false"));
        out.put("settleApply", countOf("select count(*) from settle_apply where deleted = false"));
        out.put("settleApplyAmount", countOf("select coalesce(sum(amount_total),0)::bigint "
                + "from settle_apply where deleted = false"));
        out.put("settleBillPayment", countOf("select count(*) from settle_bill_payment"));
        out.put("finExpense", countOf("select count(*) from fin_expense where deleted = false"));
        out.put("finExpenseAmount", countOf("select coalesce(sum(amount),0)::bigint "
                + "from fin_expense where deleted = false"));
        out.put("finReceivable", countOf("select count(*) from fin_receivable "
                + "where deleted = false"));
        out.put("finReceipt", countOf("select count(*) from fin_receivable_receipt"));
        return out;
    }

    private long countOf(String sql) {
        Long value = jdbc.queryForObject(sql, Long.class);
        return value == null ? 0L : value;
    }
}
