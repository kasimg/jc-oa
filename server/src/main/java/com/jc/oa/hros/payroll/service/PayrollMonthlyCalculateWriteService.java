package com.jc.oa.hros.payroll.service;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.PayrollErrorCode;
import com.jc.oa.hros.payroll.PayrollZoneHolder;
import com.jc.oa.hros.payroll.PayrollZoneSqlSupport;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyBatchView;
import com.jc.oa.hros.payroll.dto.PayrollMonthlyPeriodRequest;
import com.jc.oa.hros.payroll.entity.PayrollGroupEntity;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.entity.PayrollMonthlyEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemCategoryEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.enums.PayrollMonthlyStatusEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpActionEnum;
import com.jc.oa.hros.payroll.enums.PayrollOpModuleEnum;
import com.jc.oa.hros.payroll.factory.PayrollFactory;
import com.jc.oa.hros.payroll.mapper.PayrollEmployeeRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollItemMapper;
import com.jc.oa.hros.payroll.mapper.PayrollMonthlyMapper;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.CalcContext;
import com.jc.oa.hros.payroll.service.PayrollCalcContextService.ItemConfigRow;
import com.jc.oa.hros.payroll.service.engine.PayrollEngineCatalog;
import com.jc.oa.hros.payroll.service.engine.PayrollItemEngine;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollItemCalcConfig;
import com.jc.oa.hros.social.service.SocialWriteService;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.BiPredicate;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 月度计薪单计算写服务 (V292): 封账闸 → 快照补建 → 批态/事实闸 → 整批重做 → 社保清后写 → 刷新批记录。 */
@Service
@RequiredArgsConstructor
public class PayrollMonthlyCalculateWriteService {
    /** 缺数据警告原料 (批末一次查名再格式化) */
    private record Warning(long employeeId, String itemName, String text) {}
    /** 整批复算上下文 (模板列序 + 项目面现行定义 + prjFixed 事实包 + 计算上下文 + 警告桶) */
    private static final class RecalcBatch {
        final PayrollGroupEntity group; final List<PayrollItemEntity> templateItems;
        final Map<Long, PayrollItemEntity> items; final PayrollPrjFixedSeedService.PrjFixedFacts prjFacts;
        final CalcContext context; final int year; final int month; final List<Warning> warnings;
        RecalcBatch(PayrollGroupEntity group, List<PayrollItemEntity> templateItems, Map<Long, PayrollItemEntity> items,
                PayrollPrjFixedSeedService.PrjFixedFacts prjFacts, CalcContext context, int year, int month, List<Warning> warnings) {
            this.group = group; this.templateItems = templateItems; this.items = items; this.prjFacts = prjFacts;
            this.context = context; this.year = year; this.month = month; this.warnings = warnings;
        }
    }
    private final PayrollMonthlyMapper monthlyMapper;
    private final PayrollItemMapper itemMapper;
    private final PayrollQueryService queryService;
    private final PayrollMonthlyQueryService monthlyQueryService;
    private final PayrollFactory factory;
    private final PayrollCalcContextService calcContextService;
    private final PayrollEngineCatalog engineCatalog;
    private final PayrollArchiveGateValidator archiveGate;
    private final PayrollBatchScopeValidator batchScope;
    private final PayrollMonthlyValidator monthlyValidator;
    private final PayrollGroupMonthGateValidator groupMonthGate;
    private final PayrollOpLogWriteService opLog;
    private final PayrollMonthlyEditLogWriteService editLogWriter;
    private final PayrollMonthlyWriteService writeService;
    private final PayrollGenerateSeedService generateSeedService;
    private final PayrollPrjFixedSeedService prjFixedSeed;
    private final SocialWriteService socialWriteService;
    private final PayrollZoneValidator zoneValidator;
    private final BasePayrollPerfSnapshotWriteService basePerfSnapshotService;

    /** 整批重算 (D18/D19 五步: 考勤封账闸 → 快照补建 → 批态闸 → 事实闸 → 重做); V291 停用闸 SAL-1048;
     *  V292 未封账 SAL-1133 (补建之前, 批级无条件); 回显批摘要 + 警告清单。 */
    @Transactional
    public PayrollMonthlyBatchView calculate(PayrollMonthlyPeriodRequest req) {
        PayrollGroupEntity group = PayrollErrorCode.GROUP_NOT_FOUND.require(
                queryService.findGroupOrNull(factory.requireId(req.groupId())));
        zoneValidator.assertAttendanceGroupInCurrentZone(group.getAttGroupId());
        monthlyValidator.checkGroupEnabled(group);
        groupMonthGate.checkAttGroupSealed(group, req.year(), req.month());
        writeService.backfill(group, req.year(), req.month());
        List<PayrollMonthlyEntity> rows = monthlyQueryService.snapshotBatchRows(group.getId(), group.getAttGroupId(), req.year(), req.month());
        batchScope.checkCoversAll(rows, PayrollMonthlyEntity::getEmployeeId);
        archiveGate.checkCalculable(rows);
        List<PayrollItemEntity> templateItems = queryService.templateEnabledItems(group);
        monthlyValidator.checkTemplateItems(templateItems);
        Map<Long, PayrollItemEntity> items = batchItems(templateItems, rows);
        CalcContext context = calcContextService.loadContext(group, items,
                rows.stream().map(PayrollMonthlyEntity::getEmployeeId).toList(), req.year(), req.month());
        archiveGate.checkFacts(rows, context);
        if (!PayrollZoneHolder.isBase()) {
            socialWriteService.clearPayrollContributions(
                    rows.stream().map(PayrollMonthlyEntity::getEmployeeId).toList(), req.year(), req.month());
        }
        List<Warning> warnings = runBatchAndPersist(group, templateItems, items, context, rows, req);
        String groupName = OaTexts.text(queryService.attGroupNameOf(group.getId()));
        opLog.record(PayrollOpModuleEnum.MONTHLY, PayrollOpActionEnum.CALCULATE,
                groupName, String.format(PayrollConstants.OP_DETAIL_PERIOD_PEOPLE,
                        req.year(), req.month(), rows.size()));
        return new PayrollMonthlyBatchView(group.getId(), groupName, req.year(), req.month(),
                rows.size(), PayrollMonthlyStatusEnum.CALCULATED.code(),
                PayrollMonthlyStatusEnum.CALCULATED.text(), warningLines(warnings));
    }

    private List<Warning> runBatchAndPersist(PayrollGroupEntity group, List<PayrollItemEntity> templateItems,
            Map<Long, PayrollItemEntity> items, CalcContext context,
            List<PayrollMonthlyEntity> rows, PayrollMonthlyPeriodRequest req) {
        List<Warning> warnings = new ArrayList<>();
        RecalcBatch batch = new RecalcBatch(group, templateItems, items,
                prjFixedSeed.loadFactsFor(templateItems, req.year(), req.month()), context,
                req.year(), req.month(), warnings);
        for (PayrollMonthlyEntity row : rows) {
            recalcRow(row, batch);
            PayrollZoneSqlSupport.updateById(monthlyMapper, row, PayrollMonthlyEntity::getId, PayrollMonthlyEntity::getZone);
        }
        writeService.refreshGroupMonth(group.getId(), req.year(), req.month(), rows.size());
        if (PayrollZoneHolder.isBase()) {
            basePerfSnapshotService.saveCalcSnapshot(PayrollZoneHolder.requireBaseId(),
                    group, req.year(), req.month(), context.basePerfFacts(), rows);
        }
        return warnings;
    }

    /** 逐单重做: 列按当前模板增删, 基准值/prjFixed 重取, 再走两级引擎与三合计; 引擎重写冲销贴片并留痕。 */
    private void recalcRow(PayrollMonthlyEntity row, RecalcBatch batch) {
        PayrollEmployeeRefMapper.EmployeeRow employee = queryService.employeeRowOf(row.getEmployeeId());
        PayrollGenerateSeedService.EmployeeSeed seed = employee == null ? null
                : generateSeedService.seedFor(employee, batch.group, batch.templateItems,
                        batch.year, batch.month, batch.prjFacts);
        if (seed != null) {
            upsertContributions(row.getEmployeeId(), seed.siContributions(), batch);
        }
        List<Column> columns = PayrollCalcSupport.rebuildColumns(batch.templateItems,
                PayrollCalcSupport.readColumns(row.getItemValues()),
                seed == null ? List.of() : seed.columns());
        Map<Long, BigDecimal> patched = overriddenColumns(columns);
        BigDecimal addTotal = sum(columns, batch.items, (item, c) -> isGross(item) && isFixed(c));
        computeStage(columns, row, 1, addTotal, null, batch.context, batch.warnings);
        // 统计列 (stage 2) 依赖固定值列与 stage 1 结果, 单趟求值; 统计源禁嵌套故无需迭代
        computeStage(columns, row, 2, null, null, batch.context, batch.warnings);
        refreshDerived(columns, row, batch.items);
        editLogWriter.recordRecalcReverts(row, patched, columns);
        row.setItemValues(PayrollCalcSupport.writeColumns(columns));
        row.setStatus(PayrollMonthlyStatusEnum.CALCULATED.code());
    }

    /** 社保台账重写 (D42, 先清后写): 基地薪酬 (zone=2) 彻底旁路 hros_soc_record */
    private void upsertContributions(long employeeId,
            List<PayrollSocialRecordContributor.Contribution> contributions, RecalcBatch batch) {
        if (PayrollZoneHolder.isBase()) {
            return;
        }
        for (PayrollSocialRecordContributor.Contribution c : contributions) {
            socialWriteService.upsertContribution(employeeId, batch.year, batch.month,
                    c.fundKind(), c.baseAmount(), c.companyAmount(), c.personalAmount());
        }
    }

    /** 贴片捕获 (引擎重写前): itemId → 贴片生效值 (revert 留痕的旧值侧) */
    private static Map<Long, BigDecimal> overriddenColumns(List<Column> columns) {
        Map<Long, BigDecimal> out = new LinkedHashMap<>();
        for (Column c : columns) {
            if (Boolean.TRUE.equals(c.overridden()) && c.amount() != null) {
                out.put(c.itemId(), c.amount());
            }
        }
        return out;
    }

    /** 派生面刷新 (应税求和 → 三合计; 1b 刀: 税列手填值直接落 tax_amount, 不进应税/应发聚合) */
    private void refreshDerived(List<Column> columns, PayrollMonthlyEntity row,
            Map<Long, PayrollItemEntity> items) {
        // 统计列四布尔恒 false (PayrollItemWriteService 强制), 自然不进三合计
        BigDecimal taxable = sum(columns, items, (item, c) -> !isTax(c) && on(item.getTaxable()));
        row.setTaxableAmount(PayrollCalcSupport.money(taxable));
        row.setGrossAmount(PayrollCalcSupport.money(
                sum(columns, items, (item, c) -> !isTax(c) && on(item.getIncludeGross()))));
        row.setTaxAmount(taxAmount(columns));
        row.setNetAmount(PayrollCalcSupport.money(
                sum(columns, items, (item, c) -> on(item.getIncludeNet()))));
    }

    /** 贴片写/恢复后整行派生面刷新 (C-2; 调用方持写事务): 覆盖值参与应税/三合计, 状态不动。 */
    @Transactional(propagation = Propagation.MANDATORY)
    public void refreshDerivedAfterPatch(PayrollMonthlyEntity row, List<Column> columns) {
        Map<Long, PayrollItemEntity> items = currentItems(List.of(row));
        computeStage(columns, row, 2, null, null, patchContext(items), new ArrayList<>());
        refreshDerived(columns, row, items);
    }

    /** 贴片路径无组上下文; 统计引擎只读列值与项目配置, 不读组 —— 组/事实段全填中性值 */
    private static CalcContext patchContext(Map<Long, PayrollItemEntity> items) {
        List<ItemConfigRow> configs = items.values().stream()
                .map(i -> new ItemConfigRow(i.getId(), PayrollItemCalcConfig.read(i.getCalcConfig())))
                .toList();
        return new CalcContext(new PayrollGroupEntity(), List.of(), List.of(), List.of(), configs, List.of(), BigDecimal.ZERO, List.of(), null, List.of());
    }

    /** 按阶段逐列求值 (能力表 stage 驱动; 手填位已随类型 7 收口退役, 本方法不认具体类型) */
    private void computeStage(List<Column> columns, PayrollMonthlyEntity row, int stage, BigDecimal addTotal,
            BigDecimal taxable, CalcContext context, List<Warning> warnings) {
        for (int i = 0; i < columns.size(); i++) {
            PayrollItemValueKindEnum kind = PayrollItemValueKindEnum.ofCode(columns.get(i).valueKind());
            if (kind == null || kind.stage() != stage) {
                continue;
            }
            Column evaluated = engineCatalog.evaluate(kind, new PayrollItemEngine.Input(columns.get(i), columns,
                    row.getEmployeeId(), row.getStatYear(), row.getStatMonth(), addTotal, taxable, context));
            if (evaluated.warning() != null) {
                warnings.add(new Warning(row.getEmployeeId(), evaluated.itemName(), evaluated.warning()));
            }
            columns.set(i, evaluated);
        }
    }

    /** 警告清单格式化 (员工 · 项目：原因; 超 LIST_LIMIT 截断补「等 N 条」) */
    private List<String> warningLines(List<Warning> warnings) {
        if (warnings.isEmpty()) {
            return List.of();
        }
        Map<Long, String> names = queryService.allEmployeeRows().stream().collect(Collectors.toMap(
                PayrollEmployeeRefMapper.EmployeeRow::employeeId, r -> OaTexts.text(r.empName()), (a, b) -> a));
        List<String> lines = new ArrayList<>();
        for (Warning w : warnings.subList(0, Math.min(warnings.size(), PayrollEngineConstants.LIST_LIMIT))) {
            lines.add(String.format(PayrollEngineConstants.WARN_LINE,
                    OaTexts.text(names.get(w.employeeId())), w.itemName(), w.text()));
        }
        if (warnings.size() > PayrollEngineConstants.LIST_LIMIT) {
            lines.add(String.format(PayrollEngineConstants.WARN_MORE, warnings.size() - PayrollEngineConstants.LIST_LIMIT));
        }
        return lines;
    }

    /** 快照列个税金额 (无个税列折 0 = 该月不代扣) */
    private static BigDecimal taxAmount(List<Column> columns) {
        for (Column c : columns) {
            if (isTax(c) && c.amount() != null) {
                return c.amount();
            }
        }
        return BigDecimal.ZERO;
    }

    /** 快照列值与项目面现行定义配对求和 (加项为正、扣项为负; 项目查无该列跳过聚合, 极端态防御口径) */
    private static BigDecimal sum(List<Column> columns, Map<Long, PayrollItemEntity> items,
            BiPredicate<PayrollItemEntity, Column> include) {
        BigDecimal out = BigDecimal.ZERO;
        for (Column c : columns) {
            PayrollItemEntity item = items.get(c.itemId());
            if (item == null || !include.test(item, c)) {
                continue;
            }
            BigDecimal amount = c.amount() == null ? BigDecimal.ZERO : c.amount();
            out = isDeduct(item) ? out.subtract(amount) : out.add(amount);
        }
        return out;
    }

    /** 批内项目面: 当前模板启用项目 ∪ 批内快照 itemId 并集 (快照列可能含模板已移除项, 按 id 批查现行定义) */
    private Map<Long, PayrollItemEntity> batchItems(List<PayrollItemEntity> templateItems,
            List<PayrollMonthlyEntity> rows) {
        Set<Long> ids = new LinkedHashSet<>();
        templateItems.forEach(i -> ids.add(i.getId()));
        rows.forEach(r -> PayrollCalcSupport.readColumns(r.getItemValues()).forEach(c -> ids.add(c.itemId())));
        if (ids.isEmpty()) {
            return Map.of();
        }
        return PayrollZoneSqlSupport.selectByIds(itemMapper, PayrollItemEntity::getId, PayrollItemEntity::getZone, ids)
                .stream().collect(Collectors.toMap(PayrollItemEntity::getId, i -> i, (a, b) -> a));
    }

    /** 行级快照列项目 id 批查现行定义 (贴片派生面刷新用; 已删项目折缺失) */
    private Map<Long, PayrollItemEntity> currentItems(List<PayrollMonthlyEntity> rows) {
        return batchItems(List.of(), rows);
    }

    /** 个税列判定 (1b 刀: 按类型码判; 税列手填值仍排除在应税/应发聚合外, 其值落 tax_amount) */
    private static boolean isTax(Column c) { return c.valueKind() == PayrollItemValueKindEnum.TAX.code(); }
    private static boolean isFixed(Column c) { return c.valueKind() == PayrollItemValueKindEnum.FIXED_VALUE.code(); }
    private static boolean isGross(PayrollItemEntity i) { return i.getCategory() != null && i.getCategory() == PayrollItemCategoryEnum.GROSS.code(); }
    private static boolean isDeduct(PayrollItemEntity i) { return i.getCategory() != null && i.getCategory() == PayrollItemCategoryEnum.DEDUCTION.code(); }
    private static boolean on(Boolean flag) { return Boolean.TRUE.equals(flag); }
}
