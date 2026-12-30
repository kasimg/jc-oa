package com.jc.oa.hros.payroll.service.engine;

import com.jc.oa.common.base.OaTexts;
import com.jc.oa.hros.payroll.PayrollEngineConstants;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollAttendanceRefMapper.AttCalcRow;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.Column;
import com.jc.oa.hros.payroll.service.support.PayrollV7CalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollV7CalcSupport.FullAttendance;
import java.math.BigDecimal;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 全勤奖扣除引擎 (计算类型 7, v7 D2/D6): 全勤扣除 = 全勤奖项基数 − D2 全勤应发额 —— 单扣口径,
 * 消除原站「全勤列打折 + 扣款行再扣」双扣 (计划 §四-1; 总计划 §5 矩阵 #3 读作「全勤列 300、
 * 扣款行 30、净效果 90%」)。类型 7 改名「全勤奖扣除」并撤手填位 (V287 收口; 日报扣款独立 kind 16)。
 * D2 判定: 事假折天 > 1 天 / 缺勤 > 0 / 迟到早退合计 > 1 次 → 全扣; 恰 1 次 → 扣 10%。
 * 全勤奖项 = 项目配置绑定的固定值项目 (审批「假种绑定」对应物, 按 id 不按名); 未绑记 0 + 警告。
 */
@Component
public class PayrollLateEarlyEngine implements PayrollItemEngine {

    @Override
    public PayrollItemValueKindEnum kind() {
        return PayrollItemValueKindEnum.LATE_EARLY;
    }

    @Override
    public Result compute(Input input) {
        AttCalcRow att = input.context().sealedAttOf(input.employeeId());
        if (att == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_ATT);
        }
        Long baseItemId = input.context().configOf(input.column().itemId()).fullAttendanceItemId();
        if (baseItemId == null) {
            return Result.missing(PayrollEngineConstants.WARN_NO_FULL_ATTENDANCE);
        }
        BigDecimal base = fixedColumnAmount(input.columns(), baseItemId);
        int lateTimes = att.lateCount() + att.earlyCount();
        FullAttendance fa = PayrollV7CalcSupport.fullAttendance(base, att.personalLeaveDays(),
                att.absentDays(), lateTimes);
        return Result.of(base.subtract(fa.award()), basis(fa, base, lateTimes, att));
    }

    /** 固定值列取值 (全勤奖项不在本单模板 = 基数 0, 扣除 0) */
    private static BigDecimal fixedColumnAmount(List<Column> columns, long itemId) {
        for (Column c : columns) {
            if (c.valueKind() == PayrollItemValueKindEnum.FIXED_VALUE.code() && c.itemId() == itemId) {
                return OaTexts.nvl(c.amount());
            }
        }
        return BigDecimal.ZERO;
    }

    /** D2 依据词面 (按判定原因) */
    private static String basis(FullAttendance fa, BigDecimal base, int lateTimes, AttCalcRow att) {
        String plain = base.toPlainString();
        return switch (fa.reason()) {
            case PERSONAL_LEAVE_OVER -> String.format(PayrollEngineConstants.BASIS_PERSONAL_OVER,
                    OaTexts.nvl(att.personalLeaveDays()).toPlainString(), plain);
            case ABSENT -> String.format(PayrollEngineConstants.BASIS_ABSENT, att.absentDays(), plain);
            case LATE_MANY -> String.format(PayrollEngineConstants.BASIS_LATE_MANY, lateTimes, plain);
            case LATE_ONCE -> String.format(PayrollEngineConstants.BASIS_LATE_ONCE, plain);
            case FULL -> String.format(PayrollEngineConstants.BASIS_FULL, plain);
        };
    }
}
