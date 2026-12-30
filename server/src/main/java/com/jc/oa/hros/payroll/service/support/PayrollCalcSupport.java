package com.jc.oa.hros.payroll.service.support;

import com.fasterxml.jackson.annotation.JsonInclude;
import com.jc.oa.common.base.OaConstants;
import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemFixedModeEnum;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.YearMonth;
import java.time.format.DateTimeParseException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 算薪纯函数拆分件 (红线 16b: 纯静态进 service/support/) —— 列值快照形状单源:
 * ① 快照列形状 Column = hros_sal_monthly.item_values JSONB 数组元素
 *    [{itemId,itemName,valueKind,amount,(manual,basis,warning)}] —— 生成时按模板 item_ids 展开, 项目名/
 *    计算类型一并快照 (后续改模板/改名/改类型不影响已生成单); 固定列初值 = 项目配置值, 引擎列初值 0 等计算写。
 * ② 各计算类型的算法不在本类: 2026-11-09 组件化刀起一类型一引擎 (service/engine/, PayrollEngineCatalog
 *    分派); V283 老规则退役后「考勤折算扣款」引擎与其口径裁剪已删。
 * ③ 个税计算 (级距/累计预扣/劳务减除) 已由 1b 刀整体退役 —— 财务在 app 动态申报, 月度单手填税列。
 */
public final class PayrollCalcSupport {

    /**
     * 列值快照元素 (JSONB 存储形状 = 详情视图列形状的单源载体)。2026-11-09 组件化刀只增三个可空字段
     * (跳空序列化, 固定列快照形状不变): manual = 旧手填值 (手填位随类型 7 收口退役 V287, 仅留旧快照
     * 读取容忍, 任何写回恒 null 且不参与金额); basis = 引擎计算依据文字; warning = 缺数据未计原因
     * (结果警告清单来源); D 刀 V234 增 breakdown = 结构化计算依据明细 (计划 §2.8 依据留痕, 非统计复制;
     * 可空, 现有引擎不后补); C-2 贴片刀 V240 增覆盖贴片两位: overridden = 引擎列人工覆盖贴片在位
     * (amount 即生效值), origAmount = 覆盖时点的原计算值留档 (恢复/悬停对照用; 重算引擎重写即冲销,
     * 两字段复位)。
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Column(long itemId, String itemName, int valueKind, BigDecimal amount,
            BigDecimal manual, String basis, String warning, List<Breakdown> breakdown,
            Boolean overridden, BigDecimal origAmount) {

        /** 新列 (生成态: 无手填/无依据) */
        public static Column of(long itemId, String itemName, int valueKind, BigDecimal amount) {
            return new Column(itemId, itemName, valueKind, amount, null, null, null, null, null, null);
        }

        /** 带依据与明细的生成列 (prjFixed 固定绩效带出; 普通固定列仍走 of) */
        public static Column seeded(long itemId, String itemName, int valueKind, BigDecimal amount,
                String basis, List<Breakdown> breakdown) {
            return new Column(itemId, itemName, valueKind, amount, null, basis, null, breakdown, null, null);
        }

        /**
         * 月度单人工改值 (手填位随类型 7 收口退役 V287): 直改列值, 旧手填值不再保留/计入;
         * 引擎列改值由写服务分流为覆盖贴片 (withOverride), 固定值/个税列走本直改。
         */
        public Column withEdit(BigDecimal value) {
            return new Column(itemId, itemName, valueKind, value, null, basis, warning, breakdown,
                    overridden, origAmount);
        }

        /**
         * 引擎列覆盖贴片 (C-2): 生效值 = 覆盖值, 原计算值只在首贴时留档 (贴上再改 origAmount 不动)。
         * 贴片格走 hros_sal_monthly_edit_log override 留痕, 重算由引擎重写自然冲销。
         */
        public Column withOverride(BigDecimal value) {
            BigDecimal original = Boolean.TRUE.equals(overridden) ? origAmount : amount;
            return new Column(itemId, itemName, valueKind, money(value), null, basis, warning, breakdown,
                    true, original);
        }

        /** 撤贴片回原计算值 (C-2 恢复; 贴片位与原值留档一并复位, revert 留痕在写服务落) */
        public Column withRevert() {
            return new Column(itemId, itemName, valueKind, money(origAmount), null, basis, warning,
                    breakdown, null, null);
        }

        /**
         * 基准值格重取 (基准表格刀 D27/D28): 金额与 prjFixed 依据/明细一并刷新, 旧手填值清空;
         * 固定值列无覆盖贴片/缺数据警告, 两形态位复位 null。
         */
        public Column withBaseAmount(BigDecimal newAmount, String newBasis,
                List<Breakdown> newBreakdown) {
            return new Column(itemId, itemName, valueKind, money(newAmount), null, newBasis,
                    null, newBreakdown, null, null);
        }

        /** 引擎写回 (列名/取值方式快照不动, 旧手填值清空; 无明细) */
        public Column withResult(BigDecimal newAmount, String newBasis, String newWarning) {
            return withResult(newAmount, newBasis, newWarning, null);
        }

        /** 引擎写回带明细 (D 刀 kind 9; 列名/取值方式快照不动, 旧手填值清空) */
        public Column withResult(BigDecimal newAmount, String newBasis, String newWarning,
                List<Breakdown> newBreakdown) {
            return new Column(itemId, itemName, valueKind, newAmount, null, newBasis, newWarning,
                    newBreakdown, null, null);
        }
    }

    /**
     * 结构化计算依据明细行 (计划 §2.8: breakdown = 计算依据的展示形式, 与 basis 文本同级, 进列快照;
     * 引擎按语义填可空字段, 现役字段两类: kind 9 超量绩效 overQty/price/overAmount + prjFixed 固定绩效
     * fixedAmount —— qty 预留通用量位)。refType=task 时 refId = 任务 id, refName = 任务展示名
     * (title 回落「项目名×基地名」), dim = 计价单位。
     */
    @JsonInclude(JsonInclude.Include.NON_NULL)
    public record Breakdown(String refType, Long refId, String refName, String dim,
            BigDecimal qty, BigDecimal price, BigDecimal fixedAmount,
            BigDecimal overQty, BigDecimal overAmount, BigDecimal amount) {

        /** 超量绩效明细行 (refType=task; amount = overQty × price, 分位外层规整) */
        public static Breakdown over(long taskId, String refName, String unit,
                BigDecimal overQty, BigDecimal price, BigDecimal overAmount) {
            return new Breakdown(PayrollEngineConstants.REF_TYPE_TASK, taskId, refName, unit, null, price, null,
                    overQty, overAmount, overAmount);
        }

        /** 固定绩效带出明细行 (refType=task; amount = fixedAmount) */
        public static Breakdown fixed(long taskId, String refName, String unit, BigDecimal fixedAmount) {
            return new Breakdown(PayrollEngineConstants.REF_TYPE_TASK, taskId, refName, unit, null, null,
                    fixedAmount, null, null, fixedAmount);
        }

        /** 基地项目绩效明细行 (V465 ticket 08; refType=pricing_detail) */
        public static Breakdown basePerf(long pricingDetailId, String refName, String unit,
                BigDecimal qty, BigDecimal price, BigDecimal basePerf, BigDecimal amount) {
            return new Breakdown("pricing_detail", pricingDetailId, refName, unit, qty, price,
                    basePerf, null, null, amount);
        }
    }

    private PayrollCalcSupport() {
    }

    /** 生成态初值展开: 固定列 = 项目配置值 (缺省 0), 引擎计算列 = 0 (计算时写) */
    public static List<Column> initialColumns(List<PayrollItemEntity> items) {
        List<Column> columns = new ArrayList<>();
        for (PayrollItemEntity item : items) {
            BigDecimal initial = PayrollItemValueKindEnum.FIXED_VALUE.code() == itemKindCode(item)
                    ? nullSafe(item.getDefaultAmount()) : BigDecimal.ZERO;
            columns.add(Column.of(item.getId(), item.getName(), itemKindCode(item), money(initial)));
        }
        return columns;
    }

    /**
     * 重算列重建 (基准表格刀 D30/D39): 按当前模板列序 —— 老列保留 (每月手填/个税/手填部分/贴片原样),
     * 固定值基准值列与 prjFixed 列按 seed 重取金额与依据/明细; 新增列按类型取初值; 模板已移除列丢弃。
     * seedColumns = 与本批同模板同口径的生成态种子列 (PayrollGenerateSeedService.seedFor)。
     */
    public static List<Column> rebuildColumns(List<PayrollItemEntity> templateItems,
            List<Column> snapshots, List<Column> seedColumns) {
        Map<Long, Column> oldById = indexById(snapshots);
        Map<Long, Column> seedById = indexById(seedColumns);
        List<Column> columns = new ArrayList<>();
        for (PayrollItemEntity item : templateItems) {
            Column old = oldById.get(item.getId());
            Column seed = seedById.get(item.getId());
            columns.add(old == null ? initialColumn(item, seed) : refreshColumn(item, old, seed));
        }
        return columns;
    }

    /** 老列刷新: 固定值基准值列 (含 prjFixed) 按 seed 重取; 其余原样 (重算只重取基准值类, D28) */
    private static Column refreshColumn(PayrollItemEntity item, Column old, Column seed) {
        boolean fixed = PayrollItemValueKindEnum.ofCode(old.valueKind())
                == PayrollItemValueKindEnum.FIXED_VALUE;
        if (seed == null || !fixed || monthlyFixed(item)) {
            return old;
        }
        return old.withBaseAmount(seed.amount(), seed.basis(), seed.breakdown());
    }

    /** 新增列初值: 固定值 = seed 列 (基准值档案/统一/0, 每月手填统一/0), 其它类型 0 */
    private static Column initialColumn(PayrollItemEntity item, Column seed) {
        if (itemKindCode(item) != PayrollItemValueKindEnum.FIXED_VALUE.code()) {
            return Column.of(item.getId(), item.getName(), itemKindCode(item), BigDecimal.ZERO);
        }
        return seed != null ? seed : Column.of(item.getId(), item.getName(), itemKindCode(item),
                money(item.getDefaultAmount()));
    }

    /** 固定值且归每月手填 (V281 D39): 仅固定值类型适用, 非码值/未设折算基准值 */
    public static boolean monthlyFixed(PayrollItemEntity item) {
        return itemKindCode(item) == PayrollItemValueKindEnum.FIXED_VALUE.code()
                && PayrollItemFixedModeEnum.ofCode(item.getFixedValueMode())
                        == PayrollItemFixedModeEnum.MONTHLY;
    }

    private static Map<Long, Column> indexById(List<Column> columns) {
        Map<Long, Column> out = new LinkedHashMap<>();
        for (Column column : columns) {
            out.putIfAbsent(column.itemId(), column);
        }
        return out;
    }

    /** 快照 JSON → 列列表 (脏 JSON 走 OaJsonb 严格口径抛程序性错误, 不吞, 同模板 itemIds 展示位) */
    public static List<Column> readColumns(String json) {
        return OaJsonb.readList(json, Column.class);
    }

    /** 列列表 → 快照 JSON (写库单点) */
    public static String writeColumns(List<Column> columns) {
        return OaJsonb.write(columns);
    }

    /** 档案明细元素 (V151 hros_sal_archive.item_values JSONB 存储形状单源; 固定月额, 无 valueKind) */
    public record ArchiveItem(long itemId, BigDecimal amount) {
    }

    /** 日报结算事实行 (V287 kind 16 上下文投影: 次数 = max(0, 系统 + 调整), totalAmount = 已确认合计) */
    public record DailySettleRow(long employeeId, int lateTimes, int missTimes, BigDecimal totalAmount) {
    }

    /** 档案明细 JSON → 列表 (脏 JSON 走 OaJsonb 严格口径, 同 readColumns) */
    public static List<ArchiveItem> readArchiveItems(String json) {
        return OaJsonb.readList(json, ArchiveItem.class);
    }

    /** 档案明细 → JSON (写库单点) */
    public static String writeArchiveItems(List<ArchiveItem> items) {
        return OaJsonb.write(items);
    }

    /** 档案版本月额合计 (Σ 全部明细; 档案存的是模板列的固定月额, 合计即「月工资标准」展示口径) */
    public static BigDecimal archiveTotal(List<ArchiveItem> items) {
        BigDecimal total = BigDecimal.ZERO;
        for (ArchiveItem item : items) {
            total = total.add(nullSafe(item.amount()));
        }
        return money(total);
    }

    /** 金额规整单点 (分位 HALF_UP; long 便捷重载供次数×单价) */
    public static BigDecimal money(BigDecimal value) {
        return nullSafe(value).setScale(PayrollConstants.MONEY_SCALE, RoundingMode.HALF_UP);
    }

    public static BigDecimal money(long value) {
        return money(BigDecimal.valueOf(value));
    }

    /**
     * 任务展示名单源 (V219 展示口径): title 非空用 title, 空回落「项目名·基地名」
     * (基地名缺 = 只项目名); 量结闸清单与 kind 9 依据/breakdown 共用。
     */
    public static String taskRefName(String title, String projectName, String baseName) {
        if (OaTexts.hasText(title)) {
            return OaTexts.text(title);
        }
        String base = OaTexts.text(baseName);
        return OaTexts.text(projectName) + (OaTexts.hasText(base)
                ? PayrollEngineConstants.REF_NAME_JOIN + base : OaConstants.EMPTY);
    }

    private static BigDecimal nullSafe(BigDecimal value) {
        return value == null ? BigDecimal.ZERO : value;
    }

    /** 日报结算起算月宽容解析 (sys_config 值 → YearMonth; 空/脏值回落 SETTLE_START_DEFAULT =
     *  视同未起算, 不炸算薪; 与 report 域单源双源校验见 PayrollDailySettleParityTest) */
    public static YearMonth settleStartMonth(String raw) {
        String text = OaTexts.blankToNull(raw);
        try {
            return YearMonth.parse(text == null ? PayrollConstants.SETTLE_START_DEFAULT : text);
        } catch (DateTimeParseException e) { // swallow-ok: sys_config 脏值回落未起算默认值, 不炸算薪
            return YearMonth.parse(PayrollConstants.SETTLE_START_DEFAULT);
        }
    }

    /** 项目计算类型码 (未设折固定值, 同 PayrollItemValidator 口径; 上下文装载/日报扣款判据共用) */
    public static int itemKindCode(PayrollItemEntity item) {
        Integer kind = item.getValueKind();
        return kind == null ? PayrollItemValueKindEnum.FIXED_VALUE.code() : kind;
    }
}
