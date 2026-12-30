package com.jc.oa;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * V345 schema 硬化集成测试: settle_bill.code 唯一索引 (重复单号落库被拒)、
 * settle_bill.rounds 默认空数组、付款冲正列唯一部分索引与金额约束 (原行 >0 / 冲正行 <0)。
 */
class SettleSchemaHardeningTest extends SettleChainSupport {

    @BeforeEach
    void seedFixtures() {
        insertSup(9101, "约束供应商", "张三", "4402****9101");
    }

    @Test
    void billCodeUniqueIndexExistsAndRejectsDuplicate() {
        assertThat(jdbc.queryForObject("select count(*) from pg_indexes where schemaname = 'public' "
                + "and tablename = 'settle_bill' and indexname = 'uk_settle_bill_code'", Integer.class))
                .isEqualTo(1);
        insertBill(9501, "SB-2612-UK1", 9101, "约束供应商", "2026-12", "100", "100", "0", 2, null, null);
        assertThat(jdbc.queryForObject("select rounds::text from settle_bill where id = 9501", String.class))
                .isEqualTo("[]");
        assertThat(jdbc.queryForObject("select column_default from information_schema.columns "
                + "where table_name = 'settle_bill' and column_name = 'rounds'", String.class))
                .contains("[]");
        assertThatThrownBy(() -> insertBill(9502, "SB-2612-UK1", 9101, "约束供应商", "2026-11",
                "100", "100", "0", 2, null, null))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(rootMessage(e)).contains("uk_settle_bill_code"));
    }

    @Test
    void paymentReversalIndexAndAmountCheck() {
        insertBill(9501, "SB-2612-UK2", 9101, "约束供应商", "2026-12", "100", "100", "0", 2, null, null);
        assertThat(jdbc.queryForObject("select count(*) from pg_indexes where schemaname = 'public' "
                + "and tablename = 'settle_bill_payment' and indexname = 'uk_settle_bill_payment_reversed'",
                Integer.class)).isEqualTo(1);
        String indexDef = jdbc.queryForObject("select indexdef from pg_indexes where schemaname = 'public' "
                + "and indexname = 'uk_settle_bill_payment_reversed'", String.class);
        assertThat(indexDef).containsIgnoringCase("UNIQUE").containsIgnoringCase("WHERE");

        insertPayment(9501, "2026-12-01", "100", "原行", SMOKE_NAME);
        long originalId = jdbc.queryForObject(
                "select id from settle_bill_payment where bill_id = 9501 order by id limit 1", Long.class);
        jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, operator_name, reversed_payment_id)
                values (9501, DATE '2026-12-02', -100, 'x', ?)
                """, originalId);
        assertThatThrownBy(() -> jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, operator_name, reversed_payment_id)
                values (9501, DATE '2026-12-03', -100, 'x', ?)
                """, originalId))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(rootMessage(e)).contains("uk_settle_bill_payment_reversed"));

        assertThatThrownBy(() -> jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, operator_name, reversed_payment_id)
                values (9501, DATE '2026-12-04', -5, 'x', null)
                """))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(rootMessage(e)).contains("ck_settle_bill_payment_amount"));
        insertPayment(9501, "2026-12-05", "50", "原行二", SMOKE_NAME);
        long originalTwo = jdbc.queryForObject(
                "select id from settle_bill_payment where bill_id = 9501 and amount = 50", Long.class);
        assertThatThrownBy(() -> jdbc.update("""
                insert into settle_bill_payment (bill_id, pay_date, amount, operator_name, reversed_payment_id)
                values (9501, DATE '2026-12-06', 50, 'x', ?)
                """, originalTwo))
                .isInstanceOf(DataIntegrityViolationException.class)
                .satisfies(e -> assertThat(rootMessage(e)).contains("ck_settle_bill_payment_amount"));
    }

    private static String rootMessage(Throwable t) {
        Throwable cur = t;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        return String.valueOf(cur.getMessage());
    }
}
