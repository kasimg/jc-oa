package com.jc.oa.hros.payroll.mapper;

import com.jc.oa.hros.payroll.PayrollConstants;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 *. 日报结算只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表/只读 join 投影 +
 * 写死 deleted 过滤, 禁写; 照 PayrollAttendanceRefMapper 先例, 不改 report 域代码).
 * V487 起 report_settle_month 按考勤组×年月独立, 消费侧一律带 attGroupId 查本组结算;
 * V287 薪酬侧三处消费:
 * ① 算薪上下文装载 (kind 16 日报扣款引擎, 只取本组已确认月行);
 * ② 算薪闸 SAL-1128 (本组批月结算状态);
 * ③ 锁定前核对 SAL-1129/1130 与事前预警 (同判据).
 * 禁注入 report 域 mapper/entity.
 */
@Mapper
public interface PayrollDailySettleRefMapper {

    /** 结算月头状态行 (查无 = null, 调用方按未确认处理) */
    record SettleMonthRow(int status) {
    }

    /** 结算人月行 (次数为系统值与人事调整值, 消费方折 max(0, 系统 + 调整); totalAmount = 已确认合计) */
    record SettleRow(long employeeId, int lateCount, int adjLate, int missCount, int adjMiss,
            BigDecimal totalAmount) {
    }

    /** 组×月头状态 (0 未确认 / 1 已确认; 禁写, 只读) */
    @Select("""
        select status from report_settle_month
         where att_group_id = #{attGroupId}
           and stat_year = #{statYear} and stat_month = #{statMonth} and deleted = false
        """)
    SettleMonthRow settleStatusOf(
            @Param(PayrollConstants.PARAM_ATT_GROUP_ID) long attGroupId,
            @Param(PayrollConstants.PARAM_STAT_YEAR) int statYear,
            @Param(PayrollConstants.PARAM_STAT_MONTH) int statMonth);

    /** 已确认结算人月行 (只取本组已确认月, 未确认月不投影; 禁写, 只读) */
    @Select("""
        select r.employee_id, r.late_count, r.adj_late, r.miss_count, r.adj_miss, r.total_amount
          from report_settle_row r
          join report_settle_month m on m.id = r.settle_id and m.deleted = false
         where m.att_group_id = #{attGroupId}
           and m.stat_year = #{statYear} and m.stat_month = #{statMonth}
           and m.status = #{confirmedStatus} and r.deleted = false
        """)
    List<SettleRow> settleRows(@Param(PayrollConstants.PARAM_ATT_GROUP_ID) long attGroupId,
            @Param(PayrollConstants.PARAM_STAT_YEAR) int statYear,
            @Param(PayrollConstants.PARAM_STAT_MONTH) int statMonth,
            @Param(PayrollConstants.PARAM_CONFIRMED_STATUS) int confirmedStatus);
}