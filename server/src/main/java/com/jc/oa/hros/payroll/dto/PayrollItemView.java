package com.jc.oa.hros.payroll.dto;

import java.math.BigDecimal;
import java.util.List;

/**
 * 工资项目行视图 (列表/写端点回显共用)。
 * categoryText 出「应发/扣项」词面 (枚举单源); isSystem = 系统字段标记 (SAL-1005 禁删锚列);
 * 四布尔 = 样本四属性 (参与应发/计税/参与实发/参与企业成本);
 * defaultAmount/valueKind = 配置值 + 计算类型 (valueKindText 出词面; 自建可选 1/4~15, 3 只由播种指定;
 * V283 起类型 2 考勤折算已退役);
 * dayWageBaseItemIds/fullAttendanceItemId = 项目配置绑定 (V230 calc_config; 无配置位的类型恒空);
 * D 刀 V234: projectCode = 绑定项目编号 (回显快照, config 存内部序号+编号双字段) + unitPrices = kind 9
 * 单位单价表 + unitFixed = kind 1 按项目带出的单位固定值表 (非对应类型恒空)。
 * 1c 刀 V250: hourWageBaseItemId = 计时工资的时薪项目 (kind 12); 考勤折算扣额参数随 V283 老规则退役删除。
 * V268: statSourceItemIds = 统计(合计)列的源项目 (kind 13, 有序去重) + statOp = 统计方式 (现仅 SUM)。
 * V281: fixedValueMode/fixedValueModeText = 固定值分类 (1 基准值 / 2 每月手填; 非固定值恒 1)。
 */
public record PayrollItemView(
        Long id,
        String name,
        Integer category,
        String categoryText,
        Boolean isSystem,
        Boolean includeGross,
        Boolean taxable,
        Boolean includeNet,
        Boolean includeCost,
        Integer sortOrder,
        Boolean enabled,
        BigDecimal defaultAmount,
        Integer valueKind,
        String valueKindText,
        List<Long> dayWageBaseItemIds,
        Long fullAttendanceItemId,
        String projectCode,
        List<UnitPriceView> unitPrices,
        List<UnitFixedView> unitFixed,
        Long rateBaseItemId,
        BigDecimal rate,
        List<GroupRateView> groupRates,
        Long hourWageBaseItemId,
        List<Long> statSourceItemIds,
        String statOp,
        Integer fixedValueMode,
        String fixedValueModeText) {

    /** 单位单价行视图 (kind 9) */
    public record UnitPriceView(String unit, BigDecimal price) {
    }

    /** 单位固定值行视图 (kind 1 prjFixed) */
    public record UnitFixedView(String unit, BigDecimal amount) {
    }

    /** 按组覆写比例行视图 (kind 11; 组名由前端组列表解析, 后端只出 id) */
    public record GroupRateView(Long groupId, BigDecimal rate) {
    }
}
