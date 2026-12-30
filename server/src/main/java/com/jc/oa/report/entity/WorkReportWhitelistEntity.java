package com.jc.oa.report.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;

/**
 * 工作汇报白名单 (按员工档长期开关): 命中者不发每日未交提醒、月度结算重算时整行不出现在
 * 结算名单; 仍允许自愿提交。移出走逻辑删并留移出操作人/时刻。
 */
@Getter
@Setter
@TableName("work_report_whitelist")
public class WorkReportWhitelistEntity extends BaseEntity {

    /** 白名单员工 hros_employee.id */
    private Long employeeId;

    /** 姓名快照 (列表零 join) */
    private String employeeName;

    /** 加入原因 (可选) */
    private String reason;

    /** 加入操作人显示名快照 */
    private String operatorName;

    /** 移出操作人显示名快照 */
    private String removedOperatorName;

    /** 移出时刻 */
    private LocalDateTime removedAt;
}