package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.HireDateRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.LeaveRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ShouldDaysRow;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollHireProrateEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollLeaveProrateEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 离职折算扣款引擎单测 (V284 扣款补项 D4/D16; 纯 JVM 走注册表):
 * 扣款 = 固定应发合计 4400 × (在职应出勤 − 实际在职应出勤) ÷ 全月应出勤 22;
 * 六态判定 (命中即止): 已确认单折算 / 整月在职 0 / 最后工作日在月末后 0 / 离职单未确认警告 /
 * 入职日晚于最后工作日警告 / 未挂考勤组警告; 同月入职又离职与入职折算合计不重叠。
 */
class PayrollLeaveProrateEngineTest extends PayrollEngineFixtureSupport {

    private static final long LEAVE_PRORATE_ITEM = 15L;
    private static final BigDecimal FIXED_TOTAL = new BigDecimal("4400");
    private static final int FULL_DAYS = 22;

    private final PayrollEngineCatalog catalog = new PayrollEngineCatalog(List.of(
            new PayrollLeaveProrateEngine(), new PayrollHireProrateEngine()));

    @Test
    @DisplayName("月中离职 (整月前入职, 在职 22 / 实际 11) → 4400 × 11 ÷ 22 = 2200.00")
    void midMonthLeaveProrates() {
        CalcContext ctx = ctx(LocalDate.of(2024, 1, 5), FULL_DAYS, FULL_DAYS, 11,
                List.of(new LeaveRow(EMP, 4, LocalDate.of(2026, 10, 20))));
        Column out = eval(ctx, FIXED_TOTAL);
        assertThat(out.amount()).isEqualByComparingTo("2200.00");
        assertThat(out.basis()).contains("实际在职应出勤11").contains("入职后应出勤22")
                .contains("4400.00 × 11/22");
        assertThat(out.warning()).isNull();
    }

    @Test
    @DisplayName("整月在职 (无离职单) → 0, 依据「整月在职」, 不警告")
    void fullMonthInService() {
        CalcContext ctx = ctx(LocalDate.of(2024, 1, 5), FULL_DAYS, FULL_DAYS, FULL_DAYS, List.of());
        Column out = eval(ctx, FIXED_TOTAL);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.basis()).contains("整月在职");
        assertThat(out.warning()).isNull();
    }

    @Test
    @DisplayName("最后工作日在次月 (不早于月末) → 0, 依据「不早于月末」, 不警告")
    void leaveAfterMonthEnd() {
        CalcContext ctx = ctx(LocalDate.of(2024, 1, 5), FULL_DAYS, FULL_DAYS, FULL_DAYS,
                List.of(new LeaveRow(EMP, 4, LocalDate.of(2026, 11, 5))));
        Column out = eval(ctx, FIXED_TOTAL);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.basis()).contains("不早于月末");
        assertThat(out.warning()).isNull();
    }

    @Test
    @DisplayName("离职单未确认 (工作状态 3, 无最后工作日) → 0 + 警告「离职单未确认」")
    void leaveUnconfirmedWarns() {
        CalcContext ctx = ctx(LocalDate.of(2024, 1, 5), FULL_DAYS, FULL_DAYS, FULL_DAYS,
                List.of(new LeaveRow(EMP, 3, null)));
        Column out = eval(ctx, FIXED_TOTAL);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("离职单未确认");
    }

    @Test
    @DisplayName("入职日晚于最后工作日 (脏数据) → 0 + 警告「入职日晚于最后工作日」")
    void hireAfterLeaveWarns() {
        CalcContext ctx = ctx(LocalDate.of(2026, 10, 25), FULL_DAYS, FULL_DAYS, FULL_DAYS,
                List.of(new LeaveRow(EMP, 4, LocalDate.of(2026, 10, 20))));
        Column out = eval(ctx, FIXED_TOTAL);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("入职日晚于最后工作日");
    }

    @Test
    @DisplayName("同月 3 号入职 20 号离职: 离职折算 1200.00 + 入职折算 400.00 = 1600.00 = 4400×8÷22")
    void sameMonthHireAndLeaveDoNotOverlap() {
        CalcContext ctx = ctx(LocalDate.of(2026, 10, 3), FULL_DAYS, 20, 14,
                List.of(new LeaveRow(EMP, 4, LocalDate.of(2026, 10, 20))));
        Column leave = eval(ctx, FIXED_TOTAL);
        assertThat(leave.amount()).isEqualByComparingTo("1200.00");
        assertThat(leave.basis()).contains("实际在职应出勤14").contains("入职后应出勤20");
        Column hire = eval(PayrollItemValueKindEnum.HIRE_PRORATE, 10L, ctx, FIXED_TOTAL);
        assertThat(hire.amount()).isEqualByComparingTo("400.00");
        assertThat(leave.amount().add(hire.amount())).as("两列合计 = 固定应发 × 8 ÷ 22")
                .isEqualByComparingTo("1600.00");
    }

    @Test
    @DisplayName("全月应出勤 0 (未挂考勤组) → 0 + 警告「没有全月应出勤天数」")
    void noFullShouldDaysWarns() {
        CalcContext ctx = ctx(LocalDate.of(2024, 1, 5), 0, 0, 0,
                List.of(new LeaveRow(EMP, 4, LocalDate.of(2026, 10, 20))));
        Column out = eval(ctx, FIXED_TOTAL);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("没有全月应出勤天数");
    }

    /** 离职折算上下文 (入职日与三档应出勤独立入参; 月报行不参与本引擎判定) */
    private static CalcContext ctx(LocalDate hireDate, int fullDays, int inServiceDays, int actualDays,
            List<LeaveRow> leaves) {
        return new CalcContext(group(), List.of(att(fullDays, 0, 0, 0, "0", "0", 0)),
                List.of(new HireDateRow(EMP, hireDate)),
                List.of(new ShouldDaysRow(EMP, fullDays, inServiceDays, actualDays)),
                List.of(), List.of(), MONTH_HOURS, leaves, null, List.of());
    }

    private Column eval(CalcContext ctx, BigDecimal fixedTotal) {
        return eval(PayrollItemValueKindEnum.LEAVE_PRORATE, LEAVE_PRORATE_ITEM, ctx, fixedTotal);
    }

    private Column eval(PayrollItemValueKindEnum kind, long itemId, CalcContext ctx, BigDecimal fixedTotal) {
        Column target = column(itemId, kind);
        List<Column> columns = new ArrayList<>();
        columns.add(Column.of(BASE, "基本工资", PayrollItemValueKindEnum.FIXED_VALUE.code(), fixedTotal));
        columns.add(target);
        return catalog.evaluate(kind, new PayrollItemEngine.Input(target, columns, EMP, 2026, 10,
                fixedTotal, null, ctx));
    }
}