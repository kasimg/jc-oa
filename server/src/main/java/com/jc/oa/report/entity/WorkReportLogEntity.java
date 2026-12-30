package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作汇报留痕 (append-only: 首交/覆盖历史可追溯, 代码禁 UPDATE/DELETE)。
 * action 码即文案 (WorkReportLogAction, daily_report_log 同族)。
 */
@Getter
@Setter
@TableName("work_report_log")
public class WorkReportLogEntity extends BaseEntity {

    /** work_report.id */
    private Long reportId;

    /** 动作 (首交/覆盖) */
    private String action;

    /** 留痕说明 (可空, 复合现算) */
    private String detail;

    /** 操作人显示名快照 */
    private String operatorName;
}
