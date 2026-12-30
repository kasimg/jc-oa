package com.jc.oa;

import static org.assertj.core.api.Assertions.assertThat;

import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.service.engine.PayrollAbsentDeductEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollBaseProjectPerfEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollDailyReportDeductEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollHireProrateEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollLateEarlyEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollLeaveProrateEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollOverQtyEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollOvertimeEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollPersonalLeaveEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollRateBaseEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollSeniorityEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollSickLeaveEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollStatSumEngine;
import com.jc.oa.hros.payroll.service.engine.PayrollTimedWageEngine;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.Test;

/**
 * 计算引擎注册表守卫 (2026-11-09 薪酬项目组件化刀): {@link PayrollItemValueKindEnum} 全部
 * 「引擎计算」码位 (stage ≥ 1) 必须有引擎实现登记 —— 能力表加码漏配引擎 = 此测试红点名,
 * 不再是运行期 SAL-1119。同码重复声明在 Catalog 构造期即炸 (Collectors.toMap 重复键), 本测试另显式断言双保险。
 * 固定值 (stage 0) 不要求引擎: 吃快照值不计算。
 * 纯单测: 不启 Spring 上下文, 直接实例化全部引擎实现 (均无参构造, 纯码表/纯计算)。
 */
class PayrollEngineRegistryGuardTest {

    private final List<PayrollItemEngine> engines = List.of(
            new PayrollAbsentDeductEngine(),
            new PayrollBaseProjectPerfEngine(),
            new PayrollDailyReportDeductEngine(),
            new PayrollHireProrateEngine(),
            new PayrollLateEarlyEngine(),
            new PayrollLeaveProrateEngine(),
            new PayrollOverQtyEngine(),
            new PayrollOvertimeEngine(),
            new PayrollPersonalLeaveEngine(),
            new PayrollRateBaseEngine(),
            new PayrollSeniorityEngine(),
            new PayrollSickLeaveEngine(),
            new PayrollStatSumEngine(),
            new PayrollTimedWageEngine());

    @Test
    void everyComputedKindRegistered() {
        Set<PayrollItemValueKindEnum> covered = EnumSet.noneOf(PayrollItemValueKindEnum.class);
        for (PayrollItemEngine engine : engines) {
            assertThat(covered.add(engine.kind())).as("计算类型 %s 重复登记: %s", engine.kind(), engine).isTrue();
        }
        for (PayrollItemValueKindEnum kind : PayrollItemValueKindEnum.values()) {
            if (!kind.computed()) {
                continue;
            }
            assertThat(covered.contains(kind)).as("计算类型 %s(%s) 无引擎登记", kind.code(), kind.text()).isTrue();
        }
    }

    @Test
    void capabilityTableShape() {
        // 1b 刀: 个税引擎退役; V268 统计(合计) 是唯一 stage 2 类型 (依赖固定值列与 stage 1 结果, 单趟求值)
        Set<PayrollItemValueKindEnum> stage2 = EnumSet.of(PayrollItemValueKindEnum.STAT);
        // 自建可选 = 固定值 + v7 五类 + 超量绩效 (D 刀 kind 9) + 入职折算扣款 (C 刀 kind 10)
        // + 比例×基数 (1a 刀 kind 11 五险并入) + 计时工资 (1c 刀 kind 12) + 统计(合计) (V268 kind 13)
        // + 旷工扣除/离职折算扣款 (V284 kind 14/15) + 日报扣款 (V287 kind 16);
        // 个税只由播种指定 (防伪冒纪律; V283 起考勤折算已退役)
        Set<PayrollItemValueKindEnum> selfCreatable = EnumSet.of(PayrollItemValueKindEnum.FIXED_VALUE,
                PayrollItemValueKindEnum.SENIORITY, PayrollItemValueKindEnum.PERSONAL_LEAVE,
                PayrollItemValueKindEnum.SICK_LEAVE, PayrollItemValueKindEnum.LATE_EARLY,
                PayrollItemValueKindEnum.OVERTIME, PayrollItemValueKindEnum.OVER_QTY,
                PayrollItemValueKindEnum.HIRE_PRORATE, PayrollItemValueKindEnum.RATE_BASE,
                PayrollItemValueKindEnum.TIMED_WAGE, PayrollItemValueKindEnum.STAT,
                PayrollItemValueKindEnum.ABSENT_DEDUCT, PayrollItemValueKindEnum.LEAVE_PRORATE,
                PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT);
        for (PayrollItemValueKindEnum kind : PayrollItemValueKindEnum.values()) {
            assertThat(stage2.contains(kind) == (kind.stage() == 2)).as("%s 阶段位", kind).isTrue();
            assertThat(selfCreatable.contains(kind) == kind.selfCreatable()).as("%s 自建位", kind).isTrue();
            // 吃考勤的类型必是引擎类型
            if (kind.needsAttendance()) {
                assertThat(kind.computed()).as("%s 吃考勤必是引擎类型", kind).isTrue();
            }
        }
        // 入职折算扣款吃考勤日历不吃月报开关 (自动同步关不裁, 不进落档闸判据)
        assertThat(PayrollItemValueKindEnum.HIRE_PRORATE.needsAttendance()).isFalse();
        // 扣款补项 V284: 旷工扣除吃已落档月报 (进落档闸), 离职折算扣款纯日历不吃月报
        assertThat(PayrollItemValueKindEnum.ABSENT_DEDUCT.needsAttendance()).isTrue();
        assertThat(PayrollItemValueKindEnum.LEAVE_PRORATE.needsAttendance()).isFalse();
        // 1b 刀: 个税改手填 (stage 0), 不计算
        assertThat(PayrollItemValueKindEnum.TAX.computed()).isFalse();
        // 全部引擎实现一类一个 (构造期重复即炸, 此处对账数量)
        assertThat(engines.stream().map(PayrollItemEngine::kind).distinct().count()).isEqualTo(engines.size());
    }
}
