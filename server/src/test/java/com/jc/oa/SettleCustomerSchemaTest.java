package com.jc.oa;

import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 客户结算精度与库级约束验收 (ticket 02):
 * 系数前金额列扩宽 NUMERIC(28,12); 客户结算与明细非负检查约束;
 * 基于客户计价行的有效唯一索引 (逻辑删行不占位).
 */
class SettleCustomerSchemaTest extends SettleCustomerTestSupport {

    @Test
    void customerLineAmountColumnIsWidePrecision() {
        Map<String, Object> col = jdbc.queryForMap("select numeric_precision, numeric_scale "
                + "from information_schema.columns where table_name = 'settle_customer_line' "
                + "and column_name = 'amount'");
        assertThat(((Number) col.get("numeric_precision")).intValue()).isEqualTo(28);
        assertThat(((Number) col.get("numeric_scale")).intValue()).isEqualTo(12);
    }

    @Test
    void customerAndLineNonNegativeChecksRejectBadRows() {
        assertConstraint("ck_settle_customer_amount_total", () -> jdbc.update(
                "insert into settle_customer (project_id, period, amount_total) "
                        + "values (9102, '2026-12', -0.01)"));
        Long headerId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, start_on, end_on, amount_total) "
                + "values (9102, '2026-12', DATE '2026-12-01', DATE '2026-12-31', 10) returning id",
                Long.class);
        assertConstraint("ck_settle_customer_line_qty", () -> insertLine(headerId, 501, 801,
                "-1", "1", "1", false));
        assertConstraint("ck_settle_customer_line_ar_price", () -> insertLine(headerId, 502, 802,
                "1", "-1", "1", false));
        assertConstraint("ck_settle_customer_line_amount", () -> insertLine(headerId, 503, 803,
                "1", "1", "-1", false));
    }

    @Test
    void customerLineAllowsMultipleActiveLinesPerPricingItem() {
        Long headerId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, start_on, end_on, amount_total) "
                + "values (9102, '2026-12', DATE '2026-12-01', DATE '2026-12-31', 10) returning id",
                Long.class);
        insertLine(headerId, 601, 901, "1", "1", "1", false);
        insertLine(headerId, 601, 902, "2", "1", "2", false);
        insertLine(headerId, 601, 901, "3", "1", "3", false);
        insertLine(headerId, 601, 903, "1", "1", "1", true);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line "
                + "where customer_id = ? and customer_pricing_id = 601 and deleted = false",
                Integer.class, headerId)).isEqualTo(3);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line "
                + "where customer_id = ? and customer_pricing_id = 601", Integer.class, headerId))
                .isEqualTo(4);
        assertThat(jdbc.queryForObject("select count(*) from pg_indexes where indexname in "
                + "('uk_settle_customer_line_cp', 'uk_settle_customer_line_combo')", Integer.class))
                .isZero();
    }

    @Test
    void projectMonthUniqueIndexRejectsSecondNewRowButKeepsLegacyDuplicates() {
        Long headerId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, start_on, end_on, amount_total) "
                + "values (9102, '2026-12', DATE '2026-12-01', DATE '2026-12-31', 10) returning id",
                Long.class);
        assertConstraint("uk_settle_customer_project_month", () -> jdbc.update(
                "insert into settle_customer (project_id, period, start_on, end_on, amount_total) "
                        + "values (9102, '2026-12', DATE '2026-12-01', DATE '2026-12-15', 10)"));
        // 升级前同月多笔存量行 (legacy_dup_exempt) 保留, 不受新唯一索引限制
        Long legacyDup = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, start_on, end_on, amount_total, legacy_dup_exempt) "
                + "values (9102, '2026-12', DATE '2026-12-01', DATE '2026-12-15', 10, true) returning id",
                Long.class);
        assertThat(legacyDup).isNotEqualTo(headerId);
        // 逻辑删行不占按月唯一
        jdbc.update("insert into settle_customer (project_id, period, amount_total, deleted) "
                + "values (9102, '2026-11', 5, true)");
        jdbc.update("insert into settle_customer (project_id, period, amount_total) "
                + "values (9102, '2026-11', 6)");
        assertThat(jdbc.queryForObject("select count(*) from settle_customer where project_id = 9102 "
                + "and period = '2026-12' and deleted = false", Integer.class)).isEqualTo(2);
    }

    @Test
    void softDeletedLegacyDirtyRowsDoNotBlockConstraints() {
        Long headerId = jdbc.queryForObject("insert into settle_customer "
                + "(project_id, period, start_on, end_on, amount_total, deleted) "
                + "values (9102, '2026-12', DATE '2026-12-01', DATE '2026-12-31', -1, true) returning id",
                Long.class);
        jdbc.update("insert into settle_customer_line (customer_id, customer_pricing_id, "
                + "combination_row_id, qty, ar_price, amount, deleted) "
                + "values (?, 701, 911, -1, -1, -1, true)", headerId);
        assertThat(jdbc.queryForObject("select count(*) from settle_customer_line "
                + "where customer_id = ? and deleted = true", Integer.class, headerId)).isEqualTo(1);
    }

    private void insertLine(long customerId, long cpId, long comboId, String qty, String ar,
            String amount, boolean deleted) {
        jdbc.update("insert into settle_customer_line (customer_id, customer_pricing_id, "
                + "combination_row_id, qty, ar_price, amount, deleted) "
                + "values (?, ?, ?, ?::numeric, ?::numeric, ?::numeric, ?)",
                customerId, cpId, comboId, qty, ar, amount, deleted);
    }

    private static void assertConstraint(String name, Runnable action) {
        assertThatThrownBy(action::run)
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(rootMessage(e)).contains(name));
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return String.valueOf(cur.getMessage());
    }
}
