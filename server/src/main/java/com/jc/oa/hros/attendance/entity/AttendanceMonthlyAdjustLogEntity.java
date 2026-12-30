package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import lombok.Getter;
import lombok.Setter;

/**
 * 月报封账/改判留痕 (V202 hros_att_monthly_adjust_log, append-only —— 表名 *_log 进
 * check-standards 禁 UPDATE/DELETE 名单)。一行 = 一次管理动作 (AttendanceArchiveActionEnum:
 * 1封账/2财务落档/3解封/4改判); 改判一次改一列一行 (field/old/new 三列), 其余动作三列为空。
 */
@Getter
@Setter
@TableName("hros_att_monthly_adjust_log")
public class AttendanceMonthlyAdjustLogEntity extends BaseEntity {

    /** 月报行 (hros_att_monthly.id) */
    private Long monthlyId;

    /** 员工 (冗余, 按人查留痕免 join) */
    private Long employeeId;

    private Integer statYear;

    private Integer statMonth;

    /** 动作 (1封账/2财务落档/3解封/4改判) */
    private Integer action;

    /** 改判列名 (lateCount/earlyCount/missCardCount/absentDays…; 非改判 null) */
    private String field;

    private String oldValue;

    private String newValue;

    /** 理由 (人话, 写侧闸非空 ATT-1086) */
    private String remark;

    /** 操作人 sys_user id */
    private Long operatorUserId;
}
