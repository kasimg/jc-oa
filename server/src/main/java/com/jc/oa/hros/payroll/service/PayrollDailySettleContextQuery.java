package com.jc.oa.hros.payroll.service;

import com.jc.oa.hros.payroll.PayrollConstants;
import com.jc.oa.hros.payroll.entity.PayrollItemEntity;
import com.jc.oa.hros.payroll.enums.PayrollItemValueKindEnum;
import com.jc.oa.hros.payroll.mapper.PayrollDailySettleRefMapper;
import com.jc.oa.hros.payroll.mapper.PayrollSysConfigRefMapper;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport;
import com.jc.oa.hros.payroll.service.support.PayrollCalcSupport.DailySettleRow;
import java.time.YearMonth;
import java.util.Collection;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 日报结算事实只读查询 (V287 日报扣款): 起算月与已确认结算行的单源装配, 供算薪上下文
 * (kind 16 引擎)、算薪闸 (SAL-1128)、锁定前核对 (SAL-1129/1130) 与事前预警同口径消费。
 * 数据来自 report 域两张结算表 (只读投影 {@link PayrollDailySettleRefMapper}), 禁写。
 * 起算月 = sys_config report.settle_start_month (空/脏值回落 SETTLE_START_DEFAULT), 早于起算月
 * 不扣不警告 (D14); 只认已确认月 (D24 未确认结算不进算薪)。
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PayrollDailySettleContextQuery {

    private final PayrollDailySettleRefMapper settleRefMapper;
    private final PayrollSysConfigRefMapper sysConfigRefMapper;

    /** 起算月 (sys_config report.settle_start_month; 空/脏值回落 SETTLE_START_DEFAULT) */
    public YearMonth settleStartMonth() {
        return PayrollCalcSupport.settleStartMonth(
                sysConfigRefMapper.valueByKey(PayrollConstants.SETTLE_START_KEY));
    }

    /** 本组该月结算是否已确认 (查无月头 = 未确认; V487 按考勤组独立) */
    public boolean settledConfirmed(long attGroupId, YearMonth ym) {
        PayrollDailySettleRefMapper.SettleMonthRow month = settleRefMapper.settleStatusOf(
                attGroupId, ym.getYear(), ym.getMonthValue());
        return month != null && month.status() == PayrollConstants.SETTLE_STATUS_CONFIRMED;
    }

    /** 本组已确认结算行 (结算次数 = max(0, 系统 + 调整); 只取本组已确认月) */
    public List<DailySettleRow> settleRows(long attGroupId, YearMonth ym) {
        return settleRefMapper.settleRows(attGroupId, ym.getYear(), ym.getMonthValue(),
                        PayrollConstants.SETTLE_STATUS_CONFIRMED).stream()
                .map(r -> new DailySettleRow(r.employeeId(), Math.max(0, r.lateCount() + r.adjLate()),
                        Math.max(0, r.missCount() + r.adjMiss()), r.totalAmount()))
                .toList();
    }

    /** 上下文装载 (模板含 kind 16 且计薪月不早于起算月才有行; 其余空表 = 引擎不消费) */
    public List<DailySettleRow> loadForItems(Collection<PayrollItemEntity> items, long attGroupId,
            YearMonth ym) {
        boolean kind16 = items.stream().anyMatch(i -> PayrollItemValueKindEnum.DAILY_REPORT_DEDUCT.code()
                == PayrollCalcSupport.itemKindCode(i));
        return kind16 && !ym.isBefore(settleStartMonth()) ? settleRows(attGroupId, ym) : List.of();
    }
}