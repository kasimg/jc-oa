package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.HireDateRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ShouldDaysRow;
import com.jc.oa.hros.payroll.service.engine.PayrollDailyReportDeductEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollHireProrateEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollLateEarlyEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollOvertimeEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollPersonalLeaveEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollSeniorityEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollSickLeaveEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.DailySettleRow;
import com.jc.oa.hros.payroll.service.support.PayrollV7CalcSupport;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 计算类型引擎单测 (2026-11-09 组件化刀; 纯 JVM, 不起 Spring/库): 按调用方的方式走注册表
 * {@link PayrollEngineCatalog#evaluate} —— 给定快照列 + 批上下文, 断言列金额/依据/警告。
 * 期望值口径 = §5 矩阵 (基数 9500, 全勤奖 300, 全月应出勤 21 天 → 日工资 452.380952; 参数 30/0.4/50)。
 * 夹具 (常量/上下文构造/列装配) 在 PayrollEngineFixtureSupport。
 */
class PayrollItemEngineTest extends PayrollEngineFixtureSupport {

    private final PayrollEngineCatalog catalog = new PayrollEngineCatalog(List.of(
            new PayrollSeniorityEngine(), new PayrollPersonalLeaveEngine(), new PayrollSickLeaveEngine(),
            new PayrollLateEarlyEngine(), new PayrollOvertimeEngine(), new PayrollHireProrateEngine(),
            new PayrollDailyReportDeductEngine()));

    @Test
    @DisplayName("§5 #1 全勤: 全勤扣除 0, 工龄 2 年 = 100, 事假/病假 0, 依据写全勤")
    void fullAttendanceMonth() {
        CalcContext ctx = context(att(21, 0, 0, 0, "0", "0", 0));
        assertThat(eval(LATE, ctx).amount()).isEqualByComparingTo("0");
        assertThat(eval(LATE, ctx).basis()).contains("全勤");
        assertThat(eval(SENIORITY, ctx).amount()).isEqualByComparingTo("100");
        assertThat(eval(PERSONAL, ctx).amount()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("§5 #2 事假 1.5 天: 事假扣 = 1.5 × 452.380952 = 678.57; 超 1 天全勤 300 全扣 (单扣)")
    void personalLeaveOverOneDay() {
        CalcContext ctx = context(att(21, 0, 0, 0, "1.500", "0", 0));
        assertThat(eval(PERSONAL, ctx).amount()).isEqualByComparingTo("678.57");
        assertThat(eval(LATE, ctx).amount()).isEqualByComparingTo("300");
    }

    @Test
    @DisplayName("§5 #3 迟到 1 次: 全勤扣除 = 300 的 10% = 30 (全勤列仍 300, 净效果 90%)")
    void lateOnce() {
        CalcContext ctx = context(att(21, 1, 0, 0, "0", "0", 0));
        assertThat(eval(LATE, ctx).amount()).isEqualByComparingTo("30");
    }

    @Test
    @DisplayName("§5 #4 迟到早退合计 2 次 / 缺勤 1 天: 全勤 300 全扣")
    void lateManyAndAbsent() {
        assertThat(eval(LATE, context(att(21, 1, 1, 0, "0", "0", 0)))
                .amount()).isEqualByComparingTo("300");
        assertThat(eval(LATE, context(att(21, 0, 0, 1, "0", "0", 0)))
                .amount()).isEqualByComparingTo("300");
    }

    @Test
    @DisplayName("kind 16 日报扣款 (V287): 取已确认结算合计 + 次数依据; 早于起算月记 0 不警告; 未进结算记 0 + 警告")
    void dailyReportDeduct() {
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT;
        Column column = column(16, kind);
        List<Column> columns = new ArrayList<>(fixedColumns());
        columns.add(column);
        DailySettleRow row = new DailySettleRow(EMP, 2, 1, new BigDecimal("130"));
        Column hit = catalog.evaluate(kind,
                settleInput(column, columns, 2026, 12, settleContext(YearMonth.of(2026, 12), List.of(row))));
        assertThat(hit.amount()).isEqualByComparingTo("130");
        assertThat(hit.basis()).contains("日报结算 2026-12：迟交 2 次 / 漏交 1 次");
        assertThat(hit.warning()).isNull();

        Column early = catalog.evaluate(kind,
                settleInput(column, columns, 2026, 11, settleContext(YearMonth.of(2026, 12), List.of(row))));
        assertThat(early.amount()).isEqualByComparingTo("0");
        assertThat(early.basis()).isNull();
        assertThat(early.warning()).isNull();

        Column absent = catalog.evaluate(kind,
                settleInput(column, columns, 2026, 12, settleContext(YearMonth.of(2026, 12), List.of())));
        assertThat(absent.amount()).isEqualByComparingTo("0");
        assertThat(absent.warning()).contains("日报结算");
    }

    @Test
    @DisplayName("§5 #5 病假 1.6 天: 452.380952 × 0.4 × 1.6 = 289.52; 病假不影响全勤")
    void sickLeave() {
        CalcContext ctx = context(att(21, 0, 0, 0, "0", "1.600", 0));
        assertThat(eval(SICK, ctx).amount()).isEqualByComparingTo("289.52");
        assertThat(eval(LATE, ctx).amount()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("§5 #7 加班折钱 180 分钟 = 90; 事假 0.133 天 = 60.17, 不满 1 天全勤不扣")
    void overtimeAndSmallLeave() {
        CalcContext ctx = context(att(21, 0, 0, 0, "0.133", "0", 180));
        assertThat(eval(OT, ctx).amount()).isEqualByComparingTo("90");
        assertThat(eval(PERSONAL, ctx).amount()).isEqualByComparingTo("60.17");
        assertThat(eval(LATE, ctx).amount()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("D1 工龄: 3 年 2 个月 = 150; 当月入职 = 0; 缺入职日期记 0 + 警告")
    void seniority() {
        assertThat(PayrollV7CalcSupport.seniorityYears(LocalDate.of(2023, 8, 15), 2026, 10)).isEqualTo(3);
        assertThat(PayrollV7CalcSupport.seniorityYears(LocalDate.of(2026, 10, 15), 2026, 10)).isZero();
        assertThat(PayrollV7CalcSupport.seniorityYears(LocalDate.of(2025, 12, 15), 2026, 1)).isZero();
        CalcContext noHire = new CalcContext(group(), List.of(att(21, 0, 0, 0, "0", "0", 0)),
                List.of(), List.of(), configs(), List.of(), MONTH_HOURS, List.of(), null, List.of());
        Column out = eval(SENIORITY, noHire);
        assertThat(out.amount()).isEqualByComparingTo("0");
        assertThat(out.warning()).contains("入职日期");
    }

    @Test
    @DisplayName("缺数据兜底: 未绑日工资基数项 / 未绑全勤奖项 → 记 0 + 警告")
    void missingBindings() {
        CalcContext bare = new CalcContext(group(), List.of(att(21, 1, 0, 0, "1.000", "0", 0)),
                hires(), List.of(new ShouldDaysRow(EMP, 21, 21, 21)), List.of(), List.of(), MONTH_HOURS,
                List.of(), null, List.of());
        assertThat(eval(PERSONAL, bare).warning()).contains("日工资基数");
        assertThat(eval(LATE, bare).warning()).contains("全勤奖");
        assertThat(eval(LATE, bare).amount()).isEqualByComparingTo("0");
    }

    @Test
    @DisplayName("kind 10 入职折算 (§7.4, 纯日历不吃月报): 月中入职 10-14 (在职 14/全月 19) 固定合计 10000 → 2631.58 依据 5/19; 整月在职 0 不警告; 缺日历记警告")
    void hireProrate() {
        LocalDate mid = LocalDate.of(2026, 10, 14);
        // 月中入职: 全月应出勤 19 / 在职区间应出勤 14 / 固定应发合计 10000 (月报行缺席照算)
        Column out = evalProrate(prorateContext(19, 14, mid));
        assertThat(out.amount()).isEqualByComparingTo("2631.58");
        assertThat(out.basis()).contains("在职应出勤14 ÷ 全月应出勤19").contains("10000.00 × 5/19");
        assertThat(out.warning()).isNull();
        // 整月在职 (入职早于月初): 记 0 + 事实陈述依据, 不算缺数据警告 (设计拍板)
        Column full = evalProrate(prorateContext(19, 19, LocalDate.of(2024, 1, 5)));
        assertThat(full.amount()).isEqualByComparingTo("0");
        assertThat(full.warning()).isNull();
        assertThat(full.basis()).contains("整月在职");
        // 缺日历 (未挂考勤组, 全月应出勤 0): 记 0 + 警告 (共识 11)
        Column noCal = evalProrate(prorateContext(0, 0, mid));
        assertThat(noCal.amount()).isEqualByComparingTo("0");
        assertThat(noCal.warning()).contains("全月应出勤");
    }

    @Test
    @DisplayName("D3 分母改全月应出勤 (C 刀): 在职应出勤 14/全月 19, 事假 1.5 天 = 9500÷19×1.5 = 750.00 (不再按 14 折)")
    void dayWageDenominatorUsesFullMonth() {
        Column out = eval(PERSONAL, context(att(14, 0, 0, 0, "1.500", "0", 0),
                List.of(new ShouldDaysRow(EMP, 19, 14, 14))));
        assertThat(out.amount()).isEqualByComparingTo("750.00");
        assertThat(out.basis()).contains("全月应出勤 19 天");
    }

    // ------------------------------------------------------------ 求值夹具 (走注册表)

    private Column eval(long itemId, CalcContext ctx) {
        PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(items().get(itemId).getValueKind());
        return catalog.evaluate(kind, input(column(itemId, kind), ctx));
    }

    private static PayrollItemEngine.Input input(Column target, CalcContext ctx) {
        List<Column> columns = new ArrayList<>(fixedColumns());
        columns.add(target);
        return new PayrollItemEngine.Input(target, columns, EMP, 2026, 10, new BigDecimal("9800"), null, ctx);
    }

    /** 入职折算列求值 (无月报行钉纯日历口径; 固定应发合计 10000 对照 §7.4 走查) */
    private Column evalProrate(CalcContext ctx) {
        List<Column> columns = new ArrayList<>(fixedColumns());
        Column target = column(PRORATE, PayrollItemValueKindEnum.HIRE_PRORATE);
        columns.add(target);
        return catalog.evaluate(PayrollItemValueKindEnum.HIRE_PRORATE,
                new PayrollItemEngine.Input(target, columns, EMP, 2026, 10, new BigDecimal("10000"), null, ctx));
    }

    private static CalcContext prorateContext(int fullDays, int inServiceDays, LocalDate hireDate) {
        CalcContext base = context(att(21, 0, 0, 0, "0", "0", 0),
                List.of(new ShouldDaysRow(EMP, fullDays, inServiceDays, inServiceDays)));
        return withHireDate(base, hireDate);
    }

    /** 换入职日 (prorate 用例逐档换人; CalcContext 不可变, 重建 record) */
    private static CalcContext withHireDate(CalcContext c, LocalDate hireDate) {
        return new CalcContext(c.group(), c.attRows(), List.of(new HireDateRow(EMP, hireDate)), c.shouldDays(),
                c.itemConfigs(), c.taskOverQtys(), c.monthHours(), c.leaves(), c.dailySettleStart(),
                c.dailySettles());
    }

    /** kind 16 求值入参 (无固定应发/应税入参) */
    private static PayrollItemEngine.Input settleInput(Column column, List<Column> columns, int year,
            int month, CalcContext ctx) {
        return new PayrollItemEngine.Input(column, columns, EMP, year, month, BigDecimal.ZERO, null, ctx);
    }

    /** 换日报结算事实 (起算月 + 已确认结算行; CalcContext 不可变, 重建 record) */
    private static CalcContext settleContext(YearMonth start, List<DailySettleRow> rows) {
        CalcContext base = context(att(21, 0, 0, 0, "0", "0", 0));
        return new CalcContext(base.group(), base.attRows(), base.hireDates(), base.shouldDays(),
                base.itemConfigs(), base.taskOverQtys(), base.monthHours(), base.leaves(), start, rows);
    }
}