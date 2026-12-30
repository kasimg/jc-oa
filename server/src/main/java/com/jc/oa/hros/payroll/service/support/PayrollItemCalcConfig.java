package com.jc.oa.hros.payroll.service.support;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.common.base.handler.OaJsonb;
import com.jc.oa.hros.payroll.PayrollV7Constants;
import java.math.BigDecimal;
import java.util.List;

/**
 * 项目计算配置 (hros_sal_item.calc_config JSONB 存储形状单源; 审批控件「假种绑定」的对应物):
 * 日工资基数项 (D3 分子, 多选固定值项目) / 全勤奖项 (D2 基数, 单选固定值项目) /
 * v7 三参数 (B 刀 V231 自企业设置列下沉: 病假比例 / 工龄系数 / 加班时薪, 缺省回落 PayrollV7Constants) /
 * 项目绑定价 (D 刀 V234): kind 9 超量绩效 = projectId + unitPrices; kind 1 固定绩效带出 (prjFixed,
 * 计划 §6.3) = projectId + unitFixed。projectId = 约定项目内部序号 (事实 join 键, 一一对应),
 * projectCode = 回显快照 (写侧由编号反查序号落定, 改名不追 —— 同任务域人名快照惯例)。
 * 引擎按绑定的项目 id 取基数列、按自身配置取参数 (R4 参数随项目走), 不按列名 (改名不影响);
 * 绑定缺失 = 该项 0 + 依据标「缺绑定未计」(共识 11 缺数据兜底), 缺省绑定的播种面口径见 V230 头注。
 * 1c 刀 V250: 计时方案自 hros_sal_time_plan 收成 hourWageBaseItemId (时薪住档案, 绑一个固定值基数项);
 * 老规则扣额参数 (deduct) 随 V283 老规则退役整位删除。
 * 薪资统计列刀 V268: 统计(合计) (kind 13) = statSourceItemIds (求和的源项目, 有序去重) + statOp (统计方式,
 * 现仅 SUM)。
 */
public record PayrollItemCalcConfig(List<Long> dayWageBaseItemIds, Long fullAttendanceItemId,
        BigDecimal sickPercent, BigDecimal seniorityPerYear, BigDecimal otHourlyWage,
        Long projectId, String projectCode, List<UnitPrice> unitPrices, List<UnitFixed> unitFixed,
        Long rateBaseItemId, BigDecimal rate, List<GroupRate> groupRates,
        Long hourWageBaseItemId, List<Long> statSourceItemIds, String statOp) {

    /** 全空配置 (缺列 / 解析失败不吞 —— 脏 JSON 走 read 严格炸, 本值只作缺省) */
    public static final PayrollItemCalcConfig EMPTY =
            new PayrollItemCalcConfig(List.of(), null, null, null, null, null, null, List.of(), List.of(),
                    null, null, List.<GroupRate>of(), null, List.of(), null);

    /** 绑定位两参老形状 (槽位闸组装用; 数值参数由 mergeV7Params 续填) */
    public PayrollItemCalcConfig(List<Long> dayWageBaseItemIds, Long fullAttendanceItemId) {
        this(dayWageBaseItemIds, fullAttendanceItemId, null, null, null, null, null, List.of(), List.of(),
                null, null, List.<GroupRate>of(), null, List.of(), null);
    }

    /** 五参老形状 (B 刀 v7 参数闸组装用; 项目绑定价由 mergePrjConfig 续填) */
    public PayrollItemCalcConfig(List<Long> dayWageBaseItemIds, Long fullAttendanceItemId,
            BigDecimal sickPercent, BigDecimal seniorityPerYear, BigDecimal otHourlyWage) {
        this(dayWageBaseItemIds, fullAttendanceItemId, sickPercent, seniorityPerYear, otHourlyWage,
                null, null, List.of(), List.of(), null, null, List.<GroupRate>of(), null, List.of(), null);
    }

    /** 九参形状 (项目绑定价闸组装用; 比例×基地位由 mergeRateConfig 续填) */
    public PayrollItemCalcConfig(List<Long> dayWageBaseItemIds, Long fullAttendanceItemId,
            BigDecimal sickPercent, BigDecimal seniorityPerYear, BigDecimal otHourlyWage,
            Long projectId, String projectCode, List<UnitPrice> unitPrices, List<UnitFixed> unitFixed) {
        this(dayWageBaseItemIds, fullAttendanceItemId, sickPercent, seniorityPerYear, otHourlyWage,
                projectId, projectCode, unitPrices, unitFixed, null, null, List.<GroupRate>of(), null,
                List.of(), null);
    }

    /** 十三参老形状 (V268 前 canonical; 统计列两字段由 mergeStatConfig 续填) */
    public PayrollItemCalcConfig(List<Long> dayWageBaseItemIds, Long fullAttendanceItemId,
            BigDecimal sickPercent, BigDecimal seniorityPerYear, BigDecimal otHourlyWage,
            Long projectId, String projectCode, List<UnitPrice> unitPrices, List<UnitFixed> unitFixed,
            Long rateBaseItemId, BigDecimal rate, List<GroupRate> groupRates,
            Long hourWageBaseItemId) {
        this(dayWageBaseItemIds, fullAttendanceItemId, sickPercent, seniorityPerYear, otHourlyWage,
                projectId, projectCode, unitPrices, unitFixed, rateBaseItemId, rate, groupRates,
                hourWageBaseItemId, List.of(), null);
    }

    public PayrollItemCalcConfig {
        dayWageBaseItemIds = dayWageBaseItemIds == null ? List.of() : List.copyOf(dayWageBaseItemIds);
        unitPrices = unitPrices == null ? List.of() : List.copyOf(unitPrices);
        unitFixed = unitFixed == null ? List.of() : List.copyOf(unitFixed);
        groupRates = groupRates == null ? List.of() : List.copyOf(groupRates);
        statSourceItemIds = statSourceItemIds == null ? List.of() : List.copyOf(statSourceItemIds);
    }

    /** 有任一绑定或参数才算配置过 (写侧「清空配置」判定与视图回显口径) */
    public boolean present() {
        return !dayWageBaseItemIds.isEmpty() || fullAttendanceItemId != null
                || sickPercent != null || seniorityPerYear != null || otHourlyWage != null
                || projectId != null || !unitPrices.isEmpty() || !unitFixed.isEmpty()
                || rateBaseItemId != null || rate != null || !groupRates.isEmpty()
                || hourWageBaseItemId != null || !statSourceItemIds.isEmpty();
    }

    /** 统计(合计)列是否配了源项目 (kind 13; 引擎与生成闸判据) */
    public boolean hasStatSources() {
        return !statSourceItemIds.isEmpty();
    }

    /** 是否配了按项目带出 (kind 1 prjFixed 段; 写侧闸两件套成对) */
    public boolean hasPrjFixed() {
        return projectId != null && !unitFixed.isEmpty();
    }

    /** 病假比例 (未配置回落 V7 缺省 0.4; 引擎取值单源, R4 参数随项目走) */
    public BigDecimal sickPercentOrDefault() {
        return sickPercent == null ? PayrollV7Constants.SICK_PERCENT_DEFAULT : sickPercent;
    }

    /** 工龄系数 元/年 (未配置回落 V7 缺省 50) */
    public BigDecimal seniorityPerYearOrDefault() {
        return seniorityPerYear == null ? PayrollV7Constants.SENIORITY_PER_YEAR_DEFAULT : seniorityPerYear;
    }

    /** 比例: 组覆写优先, 回落项目默认 (可空 = 未配置; 引擎与台账聚合同源, 防两侧口径漂移) */
    public BigDecimal rateFor(long groupId) {
        for (GroupRate override : groupRates) {
            if (override.groupId() != null && override.groupId() == groupId) {
                return override.rate();
            }
        }
        return rate;
    }

    /** 加班时薪 元/h (未配置回落 V7 缺省 30) */
    public BigDecimal otHourlyWageOrDefault() {
        return otHourlyWage == null ? PayrollV7Constants.OT_HOURLY_WAGE_DEFAULT : otHourlyWage;
    }

    /** 单位单价行 (kind 9 超量绩效; 单位清单取自项目计价配置) */
    public record UnitPrice(String unit, BigDecimal price) {
    }

    /** 单位固定值行 (kind 1 prjFixed 固定绩效带出, 计划 §6.3) */
    public record UnitFixed(String unit, BigDecimal amount) {
    }

    /** 按组覆写比例行 (kind 11; 组 = 总部/各基地, 覆写优先于项目默认) */
    public record GroupRate(Long groupId, BigDecimal rate) {
    }

    /** 库内 JSON → 配置 (空/白折全空; 脏 JSON 严格炸, 同快照列 readColumns 口径) */
    public static PayrollItemCalcConfig read(String json) {
        if (!OaTexts.hasText(json)) {
            return EMPTY;
        }
        PayrollItemCalcConfigDto dto = OaJsonb.mapper().convertValue(
                OaJsonb.readMap(json), PayrollItemCalcConfigDto.class);
        return new PayrollItemCalcConfig(dto.dayWageBaseItemIds(), dto.fullAttendanceItemId(),
                dto.sickPercent(), dto.seniorityPerYear(), dto.otHourlyWage(),
                dto.projectId(), dto.projectCode(),
                dto.unitPrices() == null ? List.of() : dto.unitPrices(),
                dto.unitFixed() == null ? List.of() : dto.unitFixed(),
                dto.rateBaseItemId(), dto.rate(),
                dto.groupRates() == null ? List.of() : dto.groupRates(),
                dto.hourWageBaseItemId(),
                dto.statSourceItemIds() == null ? List.of() : dto.statSourceItemIds(), dto.statOp());
    }

    /** 配置 → 库内 JSON (写库单点) */
    public String write() {
        return OaJsonb.write(OaJsonb.toMap(new PayrollItemCalcConfigDto(dayWageBaseItemIds,
                fullAttendanceItemId, sickPercent, seniorityPerYear, otHourlyWage,
                projectId, projectCode, unitPrices, unitFixed,
                rateBaseItemId, rate, groupRates, hourWageBaseItemId,
                statSourceItemIds, statOp)));
    }

    /** JSONB 存储形状 (null 字段照老写侧形状一并落库 —— V283 迁移全表摘除已退役的 deduct 键;
     *  空 list 写 [] 保持形状稳定; 行记录即 UnitPrice/UnitFixed) */
    record PayrollItemCalcConfigDto(List<Long> dayWageBaseItemIds, Long fullAttendanceItemId,
            BigDecimal sickPercent, BigDecimal seniorityPerYear, BigDecimal otHourlyWage,
            Long projectId, String projectCode, List<UnitPrice> unitPrices, List<UnitFixed> unitFixed,
            Long rateBaseItemId, BigDecimal rate, List<GroupRate> groupRates,
            Long hourWageBaseItemId,
            List<Long> statSourceItemIds, String statOp) {
    }
}
