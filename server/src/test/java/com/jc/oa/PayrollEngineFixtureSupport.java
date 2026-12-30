package com.jc.oa;

import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.HireDateRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ItemConfigRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.LeaveRow;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ShouldDaysRow;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 计算类型引擎单测夹具 (纯 JVM, 不起 Spring/库; PayrollItemEngineTest 等共用):
 * 期望值口径 = §5 矩阵 (基数 9500, 全勤奖 300, 全月应出勤 21 天 → 日工资 452.380952; 参数 30/0.4/50)。
 * 自 PayrollItemEngineTest 拆出保 Checkstyle 300 行线。
 */
abstract class PayrollEngineFixtureSupport {

    protected static final long EMP = 7L;
    protected static final long BASE = 1, POST = 2, HOUSE = 3, FULL = 4, SENIORITY = 5;
    protected static final long PERSONAL = 6, SICK = 7, LATE = 8, OT = 9, PRORATE = 11;
    /** 月计薪工时 (21.75 × 8; CalcContext 必填段, 本夹具引擎不消费) */
    protected static final BigDecimal MONTH_HOURS = new BigDecimal("174.00");

    protected static CalcContext context(AttCalcRow att) {
        return context(att, List.of(new ShouldDaysRow(EMP, att.shouldDays(), att.shouldDays(),
                att.shouldDays())));
    }

    /** 夹具上下文 (全月/在职应出勤独立入参, 供折算与分母口径用例; 组员入职日默认 2024-01-05 整月) */
    protected static CalcContext context(AttCalcRow att, List<ShouldDaysRow> shouldDays) {
        return context(att, shouldDays, configs(), 1L);
    }

    /** 夹具上下文 (带离职口径行, 供离职折算用例) */
    protected static CalcContext context(AttCalcRow att, List<ShouldDaysRow> shouldDays,
            List<LeaveRow> leaves) {
        return context(att, shouldDays, configs(), 1L, leaves);
    }

    /** 应出勤三档独立入参 (全月/在职/实际在职; 离职窗口用例) */
    protected static CalcContext context(AttCalcRow att, int fullDays, int inServiceDays, int actualDays) {
        return context(att, List.of(new ShouldDaysRow(EMP, fullDays, inServiceDays, actualDays)));
    }

    protected static CalcContext context(AttCalcRow att, List<ShouldDaysRow> shouldDays,
            List<ItemConfigRow> configs, long groupId) {
        return context(att, shouldDays, configs, groupId, List.of());
    }

    protected static CalcContext context(AttCalcRow att, List<ShouldDaysRow> shouldDays,
            List<ItemConfigRow> configs, long groupId, List<LeaveRow> leaves) {
        PayrollGroupEntity g = group();
        g.setId(groupId);
        return new CalcContext(g, List.of(att), hires(), shouldDays, configs, List.of(), MONTH_HOURS,
                leaves, null, List.of());
    }

    protected static AttCalcRow att(int shouldDays, int late, int early, int absent, String personal,
            String sick, int otMinutes) {
        return new AttCalcRow(EMP, shouldDays, late, early, 0, absent, BigDecimal.ZERO,
                new BigDecimal(personal), new BigDecimal(sick), otMinutes);
    }

    protected static List<HireDateRow> hires() {
        return List.of(new HireDateRow(EMP, LocalDate.of(2024, 1, 5)));
    }

    protected static List<ItemConfigRow> configs() {
        PayrollItemCalcConfig dayWage = new PayrollItemCalcConfig(List.of(BASE, POST, HOUSE), null);
        return List.of(new ItemConfigRow(PERSONAL, dayWage), new ItemConfigRow(SICK, dayWage),
                new ItemConfigRow(LATE, new PayrollItemCalcConfig(List.of(), FULL)));
    }

    protected static List<Column> fixedColumns() {
        return List.of(Column.of(BASE, "基本工资", 1, new BigDecimal("8000")),
                Column.of(POST, "岗位津贴", 1, new BigDecimal("1000")),
                Column.of(HOUSE, "房补", 1, new BigDecimal("500")),
                Column.of(FULL, "全勤奖", 1, new BigDecimal("300")));
    }

    protected static Column column(long itemId, PayrollItemValueKindEnum kind) {
        return Column.of(itemId, kind.text(), kind.code(), BigDecimal.ZERO);
    }

    protected static Map<Long, PayrollItemEntity> items() {
        Map<Long, PayrollItemEntity> map = new LinkedHashMap<>();
        map.put(BASE, item(BASE, 1, 1)); map.put(POST, item(POST, 1, 1));
        map.put(HOUSE, item(HOUSE, 1, 1)); map.put(FULL, item(FULL, 1, 1));
        map.put(SENIORITY, item(SENIORITY, 1, 4)); map.put(PERSONAL, item(PERSONAL, 2, 5));
        map.put(SICK, item(SICK, 2, 6)); map.put(LATE, item(LATE, 2, 7));
        map.put(OT, item(OT, 1, 8));
        map.put(PRORATE, item(PRORATE, 2, 10));
        return map;
    }

    protected static PayrollItemEntity item(long id, int category, int kind) {
        PayrollItemEntity e = new PayrollItemEntity();
        e.setId(id); e.setCategory(category);
        e.setValueKind(kind); e.setEnabled(true);
        return e;
    }

    protected static PayrollGroupEntity group() {
        PayrollGroupEntity g = new PayrollGroupEntity();
        g.setId(1L);
        return g;
    }
}
