package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地经营任务量结逐人逐日原始产量快照 (V457 base_op_task_settle_daily):
 * 每次量结时将当月逐人逐日日报原始量固化至该版本下，供基地薪酬按日/按月算薪及历史追溯。
 */
@Getter
@Setter
@TableName("base_op_task_settle_daily")
public class BaseOpTaskSettleDailyEntity extends BaseEntity {

    /** 量结版本 id (base_op_task_settle.id) */
    private Long settleId;

    /** 任务 id (base_task.id) */
    private Long taskId;

    /** 结算月份「yyyy-MM」 */
    private String ym;

    /** 员工 id (hros_employee.id) */
    private Long empId;

    /** 员工姓名快照 */
    private String empName;

    /** 日报日期 */
    private LocalDate reportDate;

    /** 当日原始产量快照 */
    private BigDecimal qty;
}
