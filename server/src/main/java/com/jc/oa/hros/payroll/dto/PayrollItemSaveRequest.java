package com.jc.oa.hros.payroll.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.math.BigDecimal;
import java.util.List;

/**
 * POST /api/payroll/item/save 请求体 (新增/编辑工资项目, 新增/编辑合一)。
 * id 空 = 新增; category 1 应发 / 2 扣项 (SAL-1003); 四布尔属性未传回落 DB 默认口径
 * (参与应发=真 / 计税=假 / 参与实发=真 / 参与成本=假, payroll.md §2.2)。
 * 〔自研定案〕is_system 不吃请求 —— 系统标记只由 V119/V230 播种产生, 编辑保留原值 (差异②);
 * defaultAmount (V120 配置值) 可选 —— 新增缺省 0, 编辑未传保留原值, 负数/超列宽 SAL-1007。
 * 2026-11-09 组件化刀: valueKind = 计算类型 (未传 = 编辑保留 / 新增固定值; 自建可选 1/4~8, 系统项目锁定,
 * SAL-1114/1115) + 项目配置 dayWageBaseItemIds (事假/病假日工资基数项) / fullAttendanceItemId
 * (日报及迟到早退扣款的全勤奖项), 闸在 PayrollItemValidator。
 * 2026-11-10 B 刀配置下沉 (R4 参数随项目走): sickPercent/seniorityPerYear/otHourlyWage = 病假扣除 /
 * 工龄工资 / 加班补助的 v7 参数 (金额串, 空折引擎缺省), 值域闸同在 PayrollItemValidator (SAL-1117)。
 * 2026-11-10 D 刀项目绑定价 (V234): projectCode = 绑定项目编号 (项目对外 id, 后端反查内部序号落 config,
 * 同 base_task 下发先例); unitPrices = kind 9 超量绩效的单位单价表, unitFixed = kind 1 按项目带出的
 * 单位固定值表 (均金额串逐行, 闸同 SAL-1117)。非对应类型的段传了不生效 (同 v7 参数口径)。
 * 1a 刀 V248 (五险并入薪资项目): rateBaseItemId = 比例×基数的基数项目 (必选固定值应发项目) +
 * rate = 比例 (0~1 小数) + groupRates = 按组覆写 (薪资组 × 比例, 同组拒重)。
 * 1c 刀 V250 (计薪规则收编): hourWageBaseItemId = 计时工资的时薪项目 (固定值应发项目)。
 * 薪资统计列刀 V268: statSourceItemIds = 统计(合计)列的源项目 (多选, 去重保序) + statOp = 统计方式
 * (现仅 SUM, 空折 SUM); 非 kind 13 传了不生效。
 * V281 (方案 D13/D32/D39): fixedValueMode = 固定值分类 (1 基准值 / 2 每月手填; 仅固定值适用,
 * 非固定值静默归 1; 未传 = 编辑保留原值 / 新增基准值; 带按项目带出配置不许 2, SAL-1123)。
 * V283: 老规则退役, deduct/groupDeducts (考勤折算扣额参数) 字段删除。
 */
public record PayrollItemSaveRequest(
        String id,
        @NotBlank(message = "项目名称为必填") @Size(max = 50, message = "项目名称过长") String name,
        @NotNull(message = "项目类别为必填") Integer category,
        Boolean includeGross,
        Boolean taxable,
        Boolean includeNet,
        Boolean includeCost,
        Integer sortOrder,
        BigDecimal defaultAmount,
        Integer valueKind,
        List<String> dayWageBaseItemIds,
        String fullAttendanceItemId,
        String sickPercent,
        String seniorityPerYear,
        String otHourlyWage,
        String projectCode,
        List<UnitPriceParam> unitPrices,
        List<UnitFixedParam> unitFixed,
        String rateBaseItemId,
        String rate,
        List<GroupRateParam> groupRates,
        String hourWageBaseItemId,
        List<String> statSourceItemIds,
        String statOp,
        Integer fixedValueMode) {

    /** 单位单价行参数 (kind 9; 单位 + 金额串, 值域闸在 PayrollItemValidator) */
    public record UnitPriceParam(String unit, String price) {
    }

    /** 单位固定值行参数 (kind 1 prjFixed; 单位 + 金额串) */
    public record UnitFixedParam(String unit, String amount) {
    }

    /** 按组覆写比例行参数 (kind 11; 组 + 比例串) */
    public record GroupRateParam(String groupId, String rate) {
    }
}
