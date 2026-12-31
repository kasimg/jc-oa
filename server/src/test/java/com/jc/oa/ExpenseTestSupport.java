package com.jc.oa;

import com.jayway.jsonpath.JsonPath;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 财务直接费用/待归属/公共费用与多凭证去重集成测试夹具 (operating-accounts ticket 05):
 * 在报销归属月夹具上补费用读/写端点帮手与费用三表清理 (每例前后清, 不污染同 JVM 其它台账用例)。
 */
@SuppressWarnings("unchecked")
abstract class ExpenseTestSupport extends ReimAttributionTestSupport {

    protected static final String EXPENSES = "/api/expenses";
    protected static final String SAVE = "/api/expense/save";
    protected static final String ATTRIBUTE = "/api/expense/attribute";
    protected static final String CORRECT = "/api/expense/correct";
    protected static final String REFUND = "/api/expense/refund";
    protected static final String PAY = "/api/expense/pay";
    protected static final String LINK = "/api/expense/link";
    protected static final String CASH = "/api/finCashExpense";
    protected static final long BANK_ACCOUNT_ID = 9911;
    protected static final long FLOW_ID = 9591;

    @BeforeEach
    @AfterEach
    void cleanExpenseTables() {
        cleanTables("fin_expense_voucher", "fin_expense_log", "fin_expense");
        jdbc.update("delete from bank_flow_match where flow_id between 9590 and 9599");
        jdbc.update("delete from bank_flow where id between 9590 and 9599");
        jdbc.update("delete from bank_account where id between 9910 and 9919");
        resetSequence("fin_expense");
        resetSequence("fin_expense_log");
        resetSequence("fin_expense_voucher");
    }

    /** 真实财务角色会话 (财务基线 + 成本维护/流水核销/报销打款/全量项目点) */
    protected String financeSession(String username) {
        return baseSession(username, "费用财务", "finance",
                "[\"act:cost.edit\",\"act:flow.match\",\"act:reim.pay\",\"act:project.tab.all\"]", 1);
    }

    protected List<Map<String, Object>> expenseRows(String session, String query) {
        String body = getAs(session, EXPENSES + query);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? List.of() : (List<Map<String, Object>>) rows;
    }

    protected Map<String, Object> expenseRow(String session, String id) {
        return expenseRows(session, "").stream()
                .filter(r -> id.equals(String.valueOf(r.get("id"))))
                .findFirst().orElseThrow(() -> new AssertionError("缺费用行 " + id));
    }

    protected String createExpense(String session, Map<String, Object> body) {
        String resp = postAs(session, SAVE, body);
        assertOk(resp);
        return dataValue(resp, "id");
    }

    protected List<Map<String, Object>> cashRows(String session) {
        String body = getAs(session, CASH);
        assertThat(code(body)).as(body).isEqualTo("OK");
        Object rows = JsonPath.parse(body).read("$.data.rows");
        return rows == null ? List.of() : (List<Map<String, Object>>) rows;
    }

    protected String ledgerValue(String month, String proj, String key) {
        Map<String, Object> row = ledgerRow(cookie, "?month=" + month, proj, month);
        Object value = row.get(key);
        return value == null ? null : String.valueOf(value);
    }
}
