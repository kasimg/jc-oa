package com.jc.oa.hros.payroll.service;

import com.baomidou.mybatisplus.core.toolkit.Wrappers;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.entity.PayrollArchiveEntity;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollFormalAdjustModeEnum;
import com.jc.oa.hros.payroll.mapper.PayrollArchiveMapper;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.LocalDate;
import java.time.YearMonth;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import java.util.LinkedHashSet;
import java.util.Set;

/**
 * 生成态单员工种子服务 (刀5 V154; 自 PayrollCalcContextService 拆出保 300 行线):
 * 档案版本 (转正调薪三档) × 社保自动同步 (1c 刀 V250 津补贴与计时方案收编进薪资项目:
 * 补贴走项目配置值 default_amount, 时薪走档案 + kind 12 引擎, 生成期不再预填)。
 * C 刀 (2026-11-10): 生成期入离职正算系数退役 —— 基准固定列全额入单, 月中入职折算收口在
 * 「入职折算扣款」引擎 (kind 10), attendDays 降为月报参考列 (计划共识 2/3)。
 */
@Service
@RequiredArgsConstructor
public class PayrollGenerateSeedService {

    /**
     * 生成态单员工种子 (列值初表全额 + 参保聚合落账): C 刀起基准固定列全额入单, 月中入职折算
     * 改「入职折算扣款」扣减行 (kind 10 引擎计算时写), 生成期正算系数退役 (计划共识 2/3)。
     */
    public record EmployeeSeed(List<PayrollCalcSupport.Column> columns,
            List<PayrollSocialRecordContributor.Contribution> siContributions) {
    }

    /**
     * 基准值取数结果 (基准表格刀 D27: 生成与重算共用同一取数, 两处口径不漂移):
     * amounts = 项目 id → 列值; prjFixed = 按项目带出依据/明细 (无带出列查无)。
     */
    public static final class BaseValues {
        final Map<Long, BigDecimal> amounts;
        final PayrollPrjFixedSeedService.BringOuts prjFixed;

        BaseValues(Map<Long, BigDecimal> amounts, PayrollPrjFixedSeedService.BringOuts prjFixed) {
            this.amounts = amounts;
            this.prjFixed = prjFixed;
        }

        /** 项目列值 (模板外/查无折 0) */
        BigDecimal amountOf(long itemId) {
            BigDecimal value = amounts.get(itemId);
            return value == null ? BigDecimal.ZERO : value;
        }

        /** 按项目带出结果 (查无 = null) */
        PayrollPrjFixedSeedService.BringOut bringOutOf(long itemId) {
            return prjFixed.of(itemId);
        }
    }

    private final PayrollArchiveMapper archiveMapper;
    private final PayrollSocialRecordContributor socialRecordContributor;
    private final PayrollPrjFixedSeedService prjFixedSeed;

    // ==== 生成态种子 (generate 逐员工) ====

    /**
     * 单员工生成种子: 档案版本 (转正调薪三档) × 社保台账联动 × 按项目带出 (D 刀 prjFixed, 定薪优先)。
     * 档案无版本回落项目配置值 (V120 口径, prjFixed 项目除外 —— 不在册/带不出记 0, 见
     * PayrollPrjFixedSeedService); 列 = 组模板展开, 全额入单。1c 刀 V250 起津补贴与计时方案收编进
     * 薪资项目, 生成期不再预填 (补贴 = 项目配置值 default_amount, 时薪住档案由 kind 12 引擎折算)。
     */
    @Transactional(readOnly = true)
    public EmployeeSeed seedFor(PayrollEmployeeRefMapper.EmployeeRow employee, PayrollGroupEntity group,
            List<PayrollItemEntity> items, int year, int month,
            PayrollPrjFixedSeedService.PrjFixedFacts prjFixedFacts) {
        BaseValues base = baseValueMap(employee, group, items, year, month, prjFixedFacts);
        // 社保台账聚合 (1a 刀 V248): 基地薪酬 (zone=2) 彻底旁路 hros_soc_record
        List<PayrollSocialRecordContributor.Contribution> contributions = PayrollZoneHolder.isBase()
                ? List.of() : socialRecordContributor.apply(items, base.amounts, group.getId());
        List<PayrollCalcSupport.Column> columns = items.stream()
                .map(i -> seedColumn(i, base.amountOf(i.getId()), base.bringOutOf(i.getId())))
                .toList();
        return new EmployeeSeed(columns, contributions);
    }

    /**
     * 基准值取数单源 (基准表格刀 D27/D39): 每月手填固定值 → 统一金额/0, 不取档案也不带出;
     * 其余按项目带出 → 档案现值 → 统一金额 → 0。重算按档案现值重取同一函数, 生成与计算口径不分叉。
     */
    @Transactional(readOnly = true)
    public BaseValues baseValueMap(PayrollEmployeeRefMapper.EmployeeRow employee,
            PayrollGroupEntity group, List<PayrollItemEntity> items, int year, int month,
            PayrollPrjFixedSeedService.PrjFixedFacts prjFixedFacts) {
        Map<Long, BigDecimal> amounts = archiveAmounts(employee, group, year, month);
        PayrollPrjFixedSeedService.BringOuts prjFixed = prjFixedSeed.bringOuts(
                employee.employeeId(), items, prjFixedFacts, YearMonth.of(year, month), amounts);
        return new BaseValues(composeValues(items, amounts, prjFixed), prjFixed);
    }

    /** 列装配 (prjFixed 真带出行带依据与明细, 其余走普通列) */
    private static PayrollCalcSupport.Column seedColumn(PayrollItemEntity item, BigDecimal amount,
            PayrollPrjFixedSeedService.BringOut out) {
        if (out == null || out.basis() == null) {
            return PayrollCalcSupport.Column.of(item.getId(), item.getName(),
                    PayrollItemKind.kindOf(item), money(amount));
        }
        return PayrollCalcSupport.Column.seeded(item.getId(), item.getName(),
                PayrollItemKind.kindOf(item), money(amount), out.basis(), out.breakdown());
    }

    /** 列值装配 (V281 D39: 每月手填固定值 = 统一金额/0, 不取档案; 其余: 按项目带出 → 档案 → 统一金额 → 0) */
    private Map<Long, BigDecimal> composeValues(List<PayrollItemEntity> items,
            Map<Long, BigDecimal> amounts, PayrollPrjFixedSeedService.BringOuts prjFixed) {
        Map<Long, BigDecimal> values = new LinkedHashMap<>();
        for (PayrollItemEntity item : items) {
            if (PayrollCalcSupport.monthlyFixed(item)) {
                // 每月手填: 初值 = 统一金额 (没有 0), 不取个人档案; 任何重算不重取
                values.put(item.getId(), item.getDefaultAmount() == null
                        ? BigDecimal.ZERO : item.getDefaultAmount());
                continue;
            }
            PayrollPrjFixedSeedService.BringOut out = prjFixed.of(item.getId());
            if (out != null) {
                // 按项目带出 (D 刀 §6.3): 覆盖式 —— 定薪优先/带出值/不在册 0 三态在 bringOuts 内判好
                values.put(item.getId(), out.amount());
                continue;
            }
            BigDecimal fromArchive = amounts.get(item.getId());
            values.put(item.getId(), fromArchive != null ? fromArchive
                    : (item.getDefaultAmount() == null ? BigDecimal.ZERO : item.getDefaultAmount()));
        }
        return values;
    }

    /** 档案金额 (员工×计薪期版本; 转正调薪三档: 按后/按前/分段混合) */
    private Map<Long, BigDecimal> archiveAmounts(PayrollEmployeeRefMapper.EmployeeRow employee,
            PayrollGroupEntity group, int year, int month) {
        List<PayrollArchiveEntity> versions = archiveMapper.selectList(
                PayrollZoneSqlSupport.query(Wrappers.<PayrollArchiveEntity>lambdaQuery()
                        .eq(PayrollArchiveEntity::getEmployeeId, employee.employeeId())
                        .orderByAsc(PayrollArchiveEntity::getEnableDate), PayrollArchiveEntity::getZone));
        if (versions.isEmpty()) {
            return Map.of();
        }
        YearMonth ym = YearMonth.of(year, month);
        LocalDate monthStart = ym.atDay(1);
        LocalDate monthEnd = ym.atEndOfMonth();
        PayrollArchiveEntity current = latestAt(versions, monthStart);
        if (current == null) {
            current = versions.get(0);
        }
        LocalDate formal = employee.formalDate();
        boolean formalInMonth = formal != null && !formal.isBefore(monthStart) && !formal.isAfter(monthEnd);
        int mode = group.getFormalAdjustMode() == null ? 1 : group.getFormalAdjustMode();
        if (formalInMonth && mode != PayrollFormalAdjustModeEnum.AFTER_FORMAL.code()) {
            PayrollArchiveEntity before = latestAt(versions, formal.minusDays(1));
            PayrollArchiveEntity after = latestAt(versions, formal);
            if (mode == PayrollFormalAdjustModeEnum.BEFORE_FORMAL.code() && before != null) {
                return itemsOf(before);
            }
            if (mode == PayrollFormalAdjustModeEnum.SPLIT.code() && before != null && after != null) {
                return splitAmounts(before, after, formal, ym);
            }
        }
        return itemsOf(current);
    }

    /** 分段混合 (转正日切分: 转正前天数/全月 × 前版 + 余量 × 后版) */
    private Map<Long, BigDecimal> splitAmounts(PayrollArchiveEntity before, PayrollArchiveEntity after,
            LocalDate formal, YearMonth ym) {
        int totalDays = ym.lengthOfMonth();
        int beforeDays = formal.getDayOfMonth() - 1;
        BigDecimal beforeRatio = BigDecimal.valueOf(beforeDays)
                .divide(BigDecimal.valueOf(totalDays), 6, RoundingMode.HALF_UP);
        BigDecimal afterRatio = BigDecimal.ONE.subtract(beforeRatio);
        Map<Long, BigDecimal> beforeMap = itemsOf(before);
        Map<Long, BigDecimal> afterMap = itemsOf(after);
        Set<Long> keys = new LinkedHashSet<>();
        keys.addAll(beforeMap.keySet());
        keys.addAll(afterMap.keySet());
        Map<Long, BigDecimal> out = new LinkedHashMap<>();
        for (Long key : keys) {
            BigDecimal b = beforeMap.getOrDefault(key, BigDecimal.ZERO);
            BigDecimal a = afterMap.getOrDefault(key, BigDecimal.ZERO);
            out.put(key, b.multiply(beforeRatio).add(a.multiply(afterRatio))
                    .setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP));
        }
        return out;
    }

    /** 生效日 ≤ 指定日的最新版本 (可空) */
    private PayrollArchiveEntity latestAt(List<PayrollArchiveEntity> versions, LocalDate date) {
        PayrollArchiveEntity hit = null;
        for (PayrollArchiveEntity version : versions) {
            if (version.getEnableDate() != null && !version.getEnableDate().isAfter(date)) {
                hit = version;
            }
        }
        return hit;
    }

    private Map<Long, BigDecimal> itemsOf(PayrollArchiveEntity version) {
        return PayrollCalcSupport.readArchiveItems(version.getItemValues()).stream()
                .collect(Collectors.toMap(PayrollCalcSupport.ArchiveItem::itemId,
                        i -> i.amount() == null ? BigDecimal.ZERO : i.amount(), (a, b) -> a));
    }

    private static BigDecimal money(BigDecimal value) {
        return value == null ? BigDecimal.ZERO
                : value.setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }


    /** 项目取值方式判定 (valueKind 快照码; 固定 1 / 个税手填 3; V283 起考勤折算 2 已退役) */
    static final class PayrollItemKind {
        private static int kindOf(PayrollItemEntity item) {
            return item.getValueKind() == null ? 1 : item.getValueKind();
        }
    }
}
