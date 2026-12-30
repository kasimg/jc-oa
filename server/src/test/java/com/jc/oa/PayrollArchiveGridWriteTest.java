package com.jc.oa;

import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 基准值表格写口 (2026-11-27 基准表格刀; 方案 §2.2、D2-D9、D40):
 * 改格落所选月 1 号版 / 同月再改同日覆盖合并 / 清空去项 / 清到空可保存 / 未来版本不动;
 * 并发两请求改同人不同格 → advisory lock 串行化, 最终恰一版有效且两处修改都在。
 */
class PayrollArchiveGridWriteTest extends PayrollArchiveGridTestSupport {

    @Test
    @DisplayName("改格落版: 无版本新增月1号版 → 同月再改覆盖合并 → 清空去项 → 清到空可保存, 未来版本不动")
    void cellWriteOverwritesSameMonthAndKeepsOtherDates() {
        // 留痕表 append-only 跨方法不清 (夹具注释): 按本方法增量断言, 不吃前序方法同员工名的行
        int createdBefore = opLogCount(1);
        int adjustedBefore = opLogCount(14);
        LocalDate monthStart = LocalDate.of(YEAR, MONTH, 1);
        firstCellCreatesVersion(monthStart);
        secondCellMergesSameDay(monthStart);
        clearCells(monthStart);
        assertFutureVersionUntouched(monthStart);
        assertOpLogTrail(createdBefore, adjustedBefore);
    }

    /** 本员工名留痕行数 (module 8 = 档案; action 1 新建 / 14 调整) */
    private int opLogCount(int action) {
        return jdbc.queryForObject("select count(*) from hros_sal_op_log where module = 8 "
                + "and action = ? and target = ?", Integer.class, action, "网格甲");
    }

    private void firstCellCreatesVersion(LocalDate monthStart) {
        assertThat(code(cellAs(adminSession, empFirst, YEAR, MONTH, itemA, "9000"))).isEqualTo("OK");
        assertThat(totalVersions(empFirst)).isEqualTo(1);
        assertThat(validVersions(empFirst)).isEqualTo(1);
        assertThat(enableDateOfValid(empFirst)).isEqualTo(monthStart);
        assertThat(itemCountOn(empFirst, monthStart)).isEqualTo(1);
        assertThat(amountOn(empFirst, monthStart, itemA)).isEqualByComparingTo("9000");
        assertThat(amountOn(empFirst, monthStart, itemMonthly)).isNull();
    }

    private void secondCellMergesSameDay(LocalDate monthStart) {
        assertThat(code(cellAs(adminSession, empFirst, YEAR, MONTH, itemB, "500"))).isEqualTo("OK");
        assertThat(totalVersions(empFirst)).isEqualTo(2);
        assertThat(validVersions(empFirst)).isEqualTo(1);
        assertThat(itemCountOn(empFirst, monthStart)).isEqualTo(2);
        assertThat(amountOn(empFirst, monthStart, itemA)).isEqualByComparingTo("9000");
        assertThat(amountOn(empFirst, monthStart, itemB)).isEqualByComparingTo("500");
    }

    private void clearCells(LocalDate monthStart) {
        assertThat(code(cellAs(adminSession, empFirst, YEAR, MONTH, itemA, null))).isEqualTo("OK");
        assertThat(totalVersions(empFirst)).isEqualTo(3);
        assertThat(validVersions(empFirst)).isEqualTo(1);
        assertThat(itemCountOn(empFirst, monthStart)).isEqualTo(1);
        assertThat(amountOn(empFirst, monthStart, itemA)).isNull();
        assertThat(amountOn(empFirst, monthStart, itemB)).isEqualByComparingTo("500");
        assertThat(code(cellAs(adminSession, empFirst, YEAR, MONTH, itemB, null))).isEqualTo("OK");
        assertThat(totalVersions(empFirst)).isEqualTo(4);
        assertThat(validVersions(empFirst)).isEqualTo(1);
        assertThat(itemCountOn(empFirst, monthStart)).isZero();
    }

    private void assertFutureVersionUntouched(LocalDate monthStart) {
        LocalDate futureDate = LocalDate.of(YEAR, 12, 1);
        String future = postAs(adminSession, "/api/payroll/archive/save", Map.of(
                "employeeId", String.valueOf(empFirst), "enableDate", futureDate.toString(), "source", 2,
                "items", List.of(Map.of("itemId", String.valueOf(itemA), "amount", "10000"))));
        assertThat(code(future)).as(future).isEqualTo("OK");
        assertThat(code(cellAs(adminSession, empFirst, YEAR, MONTH, itemA, "9500"))).isEqualTo("OK");
        assertThat(validVersions(empFirst)).isEqualTo(2);
        assertThat(amountOn(empFirst, monthStart, itemA)).isEqualByComparingTo("9500");
        assertThat(amountOn(empFirst, futureDate, itemA)).isEqualByComparingTo("10000");
    }

    private void assertOpLogTrail(int createdBefore, int adjustedBefore) {
        assertThat(opLogCount(1) - createdBefore).as("新建版本留痕恰 1 条").isEqualTo(1);
        assertThat(opLogCount(14) - adjustedBefore).as("格值调整留痕").isEqualTo(5);
        // 清空轨迹词面含旧值 → 空 (旧值词面 = JSONB 里读回的原值, 尾零归一由 PG jsonb 数字形状决定)
        List<String> details = jdbc.queryForList("select detail from hros_sal_op_log where module = 8 "
                + "and target = ? order by id", String.class, "网格甲");
        assertThat(details).contains("AGR-基准甲：9000.0→");
    }

    private LocalDate enableDateOfValid(long employeeId) {
        return jdbc.queryForObject("select enable_date from hros_sal_archive where employee_id = ? "
                + "and deleted = false", LocalDate.class, employeeId);
    }

    @Test
    @DisplayName("并发 (D40): 两请求同时改同人不同格 → 最终恰一版有效且两处修改都在")
    void concurrentCellWritesSerializeToOneVersion() throws Exception {
        int threads = 2;
        CyclicBarrier barrier = new CyclicBarrier(threads);
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        try {
            List<Future<String>> futures = List.of(
                    pool.submit(() -> {
                        barrier.await(10, TimeUnit.SECONDS);
                        return cellAs(adminSession, empFirst, YEAR, MONTH, itemA, "9000");
                    }),
                    pool.submit(() -> {
                        barrier.await(10, TimeUnit.SECONDS);
                        return cellAs(adminSession, empFirst, YEAR, MONTH, itemB, "500");
                    }));
            for (Future<String> future : futures) {
                String resp = future.get(30, TimeUnit.SECONDS);
                assertThat(code(resp)).as(resp).isEqualTo("OK");
            }
        } finally {
            pool.shutdownNow();
        }
        LocalDate monthStart = LocalDate.of(YEAR, MONTH, 1);
        assertThat(validVersions(empFirst)).isEqualTo(1);
        assertThat(totalVersions(empFirst)).isEqualTo(2);
        assertThat(itemCountOn(empFirst, monthStart)).isEqualTo(2);
        assertThat(amountOn(empFirst, monthStart, itemA)).isEqualByComparingTo("9000");
        assertThat(amountOn(empFirst, monthStart, itemB)).isEqualByComparingTo("500");
    }
}