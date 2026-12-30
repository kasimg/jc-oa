package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper.TaskDailyQtyRow;
import com.jc.oa.hros.payroll.mapper.PayrollTaskRefMapper.TaskMemberRow;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Breakdown;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 固定绩效带出种子服务 (D 刀 V234, 计划 §6.3, kind 1 + calc_config.prjFixed 生成期带出):
 * 组员命中在册 (join_date ≤ 月末 ∧ quit_date 为空或 ≥ 月初, 成员关系 = base_task_member)
 * → 按其单位取 prjFixed.unitFixed[].amount 写入固定列。口径三条 (§6.3 拍板):
 * ① 覆盖式带出不叠加 —— 一人当月同一项目命中多任务只带出一份, 单位取「当月主做方量」最大
 *    的任务 (日报 Σ 单量, 平量取任务 id 小者; 依据注明多单位取法);
 * ② 无定薪版本时生效, 有定薪以定薪优先 (带出是「兜底标准」, 定薪是「个人特批」) ——
 *    归档值已在该项目的列上 = 不带出;
 * ③ 带不出 (当月不在册) 列记 0 不警告 (不是异常, 没在项目上干活)。
 * 事实经 {@link PayrollTaskRefMapper} 纯投影 (成员行 + 日报原始单量行, 不聚合 SQL), 金额只在薪酬侧。
 */
@Service
@RequiredArgsConstructor
public class PayrollPrjFixedSeedService {

    /** 单列带出结果 (amount = 列值; basis/breakdown 仅真带出行携带) */
    public record BringOut(BigDecimal amount, String basis, List<Breakdown> breakdown) {
    }

    /** 一名员工的按项目带出集 (具名出参, 红线①; itemId → BringOut 语义收在 of) */
    public record BringOuts(List<Row> rows) {

        /** 项目 id 取带出 (查无 = null) */
        public BringOut of(long itemId) {
            for (Row row : rows) {
                if (row.itemId() == itemId) {
                    return row.bring();
                }
            }
            return null;
        }

        /** 项目 id × 带出结果行 */
        public record Row(long itemId, BringOut bring) {
        }
    }

    /** 事实包 (一次批量装载, 生成循环逐人复用; EMPTY = 模板没挂 prjFixed 不查库) */
    public record PrjFixedFacts(List<TaskMemberRow> members, List<TaskDailyQtyRow> dailies) {

        public static final PrjFixedFacts EMPTY = new PrjFixedFacts(List.of(), List.of());
    }

    private final PayrollTaskRefMapper taskRefMapper;

    /** 事实批量装载 (生成前一次; 成员全量单查 Java 窗口过滤, 日报按月窗口) */
    @Transactional(readOnly = true)
    public PrjFixedFacts loadFacts(int year, int month) {
        YearMonth ym = YearMonth.of(year, month);
        return new PrjFixedFacts(taskRefMapper.memberRows(),
                taskRefMapper.dailyRows(ym.atDay(1), ym.atEndOfMonth()));
    }

    /** 模板挂了 prjFixed 才装载事实 (未挂恒空包, 不查任务域); 生成/补建/重算共用同一装载口 */
    @Transactional(readOnly = true)
    public PrjFixedFacts loadFactsFor(List<PayrollItemEntity> items, int year, int month) {
        boolean anyPrjFixed = items.stream()
                .anyMatch(i -> PayrollItemCalcConfig.read(i.getCalcConfig()).hasPrjFixed());
        return anyPrjFixed ? loadFacts(year, month) : PrjFixedFacts.EMPTY;
    }

    /**
     * 一名员工 × 各 prjFixed 项目的带出集: 定薪优先在入参归档值判定, 未带出 (不在册/缺单位配置/有定薪)
     * = amount 0 且无依据。只对挂了 prjFixed 的固定值项目出行。
     */
    public BringOuts bringOuts(long employeeId, List<PayrollItemEntity> items,
            PrjFixedFacts facts, YearMonth ym, Map<Long, BigDecimal> archivedAmounts) {
        List<BringOuts.Row> rows = new ArrayList<>();
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();
        for (PayrollItemEntity item : items) {
            PayrollItemCalcConfig config = PayrollItemCalcConfig.read(item.getCalcConfig());
            if (PayrollItemValueKindEnum.ofCode(item.getValueKind()) != PayrollItemValueKindEnum.FIXED_VALUE
                    || !config.hasPrjFixed()) {
                continue;
            }
            rows.add(new BringOuts.Row(item.getId(), bringOut(employeeId, config, facts, monthStart, monthEnd,
                    archivedAmounts.get(item.getId()))));
        }
        return new BringOuts(rows);
    }

    /** 单项目带出: 定薪优先 → 在册主任务单位取值 → 不在册/缺配置记 0 */
    private static BringOut bringOut(long employeeId, PayrollItemCalcConfig config, PrjFixedFacts facts,
            LocalDate monthStart, LocalDate monthEnd, BigDecimal archived) {
        if (archived != null) {
            return new BringOut(archived, null, null);
        }
        List<TaskMemberRow> candidates = new ArrayList<>();
        for (TaskMemberRow m : facts.members()) {
            if (m.empId() == employeeId && m.projectId() == config.projectId()
                    && inService(m, monthStart, monthEnd)) {
                candidates.add(m);
            }
        }
        if (candidates.isEmpty()) {
            return new BringOut(BigDecimal.ZERO, null, null);
        }
        TaskMemberRow main = mainTask(candidates, facts, employeeId);
        BigDecimal amount = unitFixedAmount(config, main.unit());
        if (amount == null) {
            return new BringOut(BigDecimal.ZERO, null, null);
        }
        String refName = PayrollCalcSupport.taskRefName(main.title(), main.projectName(), main.baseName());
        long distinctUnits = candidates.stream().map(m -> OaTexts.text(m.unit())).distinct().count();
        String basis = String.format(PayrollEngineConstants.BASIS_PRJ_FIXED, refName,
                OaTexts.text(main.unit()), amount.toPlainString())
                + (distinctUnits > 1 ? PayrollEngineConstants.BASIS_PRJ_FIXED_MAIN : OaConstants.EMPTY);
        return new BringOut(amount, basis,
                List.of(Breakdown.fixed(main.taskId(), refName, OaTexts.text(main.unit()), amount)));
    }

    /** 在册判定 (§6.2 口径; join ≤ 月末 ∧ quit 空或 ≥ 月初 —— 区间交叠即当月成员, 边界单测钉) */
    private static boolean inService(TaskMemberRow m, LocalDate monthStart, LocalDate monthEnd) {
        return m.joinDate() != null && !m.joinDate().isAfter(monthEnd)
                && (m.quitDate() == null || !m.quitDate().isBefore(monthStart));
    }

    /** 主任务 = 当月日报 Σ 单量最大 (平量取 id 小; 候选同任务多行不存在 —— base_task_member 同任务一行) */
    private static TaskMemberRow mainTask(List<TaskMemberRow> candidates, PrjFixedFacts facts, long employeeId) {
        Map<Long, BigDecimal> qtyByTask = new LinkedHashMap<>();
        for (TaskDailyQtyRow d : facts.dailies()) {
            if (d.empId() == employeeId) {
                qtyByTask.merge(d.taskId(), OaTexts.nvl(d.qty()), BigDecimal::add);
            }
        }
        TaskMemberRow main = null;
        BigDecimal mainQty = null;
        for (TaskMemberRow c : candidates) {
            BigDecimal qty = qtyByTask.getOrDefault(c.taskId(), BigDecimal.ZERO);
            if (main == null || qty.compareTo(mainQty) > 0
                    || (qty.compareTo(mainQty) == 0 && c.taskId() < main.taskId())) {
                main = c;
                mainQty = qty;
            }
        }
        return main;
    }

    /** 单位固定值 (查无 = null → 列 0, 写侧单位清单与任务单位同源自项目计价配置) */
    private static BigDecimal unitFixedAmount(PayrollItemCalcConfig config, String unit) {
        for (PayrollItemCalcConfig.UnitFixed row : config.unitFixed()) {
            if (OaTexts.text(row.unit()).equals(OaTexts.text(unit))) {
                return row.amount() == null ? BigDecimal.ZERO : row.amount();
            }
        }
        return null;
    }
}
