package com.jc.oa.project.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.AppendOnlyEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 日报操作留痕 (V25, append-only) → bootstrap dailyLogs {at,action,detail,operator}。
 */
@Getter
@Setter
@TableName("daily_report_log")
public class DailyReportLogEntity extends AppendOnlyEntity {

    private Long reportId;

    private String action;

    private String detail;

    /** 操作人显示名 (列直存, 不经 created_by 反查) */
    private String operatorName;
}
