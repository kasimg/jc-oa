package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.math.BigDecimal;
import lombok.Getter;
import lombok.Setter;

/**
 * 日报结算人月行 (一人一行, 唯一索引 settle_id+employee_id 部分唯一)。
 * system 次数由重算覆盖, adj_* (人事微调) 不冲; 金额按结算次数 (= max(0, system+adj)) 走阶梯。
 * late_dates / miss_dates = JSONB [{date,time}] (迟交带首交时刻, 漏交 time 为空)。
 */
@Getter
@Setter
@TableName(value = "report_settle_row", autoResultMap = true)
public class ReportSettleRowEntity extends BaseEntity {

    /** 月头 id */
    private Long settleId;

    /** hros_employee.id */
    private Long employeeId;

    /** 姓名快照 (列表零 join) */
    private String employeeName;

    /** 应交天数 (= 按时 + 迟交 + 漏交 + 未到截止 + 待排班) */
    private Integer shouldDays;

    /** 按时天数 */
    private Integer onTimeDays;

    /** 系统迟交次数 */
    private Integer lateCount;

    /** 系统漏交次数 */
    private Integer missCount;

    /** 未到截止窗口数 (窗口还开着, 不计) */
    private Integer pendingCount;

    /** 待排班窗口数 (排班制未排到, 不计) */
    private Integer unscheduledCount;

    /** 人事调整迟到次数 (可负) */
    private Integer adjLate;

    /** 人事调整漏交次数 (可负) */
    private Integer adjMiss;

    /** 迟交扣款 (阶梯) */
    private BigDecimal lateAmount;

    /** 漏交扣款 (阶梯) */
    private BigDecimal missAmount;

    /** 合计扣款 */
    private BigDecimal totalAmount;

    /** 迟交日期清单 [{date,time}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String lateDates;

    /** 漏交日期清单 [{date,time}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String missDates;

    /** 未到截止日期清单 [{date,time}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String pendingDates;

    /** 待排班日期清单 [{date,time}] */
    @TableField(typeHandler = JsonbTypeHandler.class)
    private String unscheduledDates;
}