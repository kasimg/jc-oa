package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 日报结算人事微调留痕 (append-only; 每次调整一行, 禁 UPDATE/DELETE)。
 * tip 里按 row_id 倒序展示历次记录 (谁/何时/加减几次/原因)。
 */
@Getter
@Setter
@TableName("report_settle_adjust_log")
public class ReportSettleAdjustLogEntity extends AppendOnlyEntity {

    /** 月头 id */
    private Long settleId;

    /** report_settle_row.id */
    private Long rowId;

    /** hros_employee.id */
    private Long employeeId;

    /** 迟交加减几次 (可负) */
    private Integer lateDelta;

    /** 漏交加减几次 (可负) */
    private Integer missDelta;

    /** 原因 (必填) */
    private String reason;
}