package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import lombok.Getter;
import lombok.Setter;
import lombok.EqualsAndHashCode;

/**
 * 基地门户每日分任务工时与产量统一录入实体（V491）。
 */
@Getter
@Setter
@EqualsAndHashCode(callSuper = true)
@TableName("base_portal_daily_entry")
public class BasePortalDailyEntryEntity extends BaseEntity {

    /** 隔离区编码（固定 2 = 基地经营） */
    private Integer zone;
    /** 基地 ID */
    private Long baseId;
    /** 员工/用户 ID */
    private Long userId;
    /** 录入日期 */
    private LocalDate entryDate;
    /** 基地任务 ID（0 表示当日纯打卡锚点行） */
    private Long taskId;
    /** 当日分任务出勤工时（0.5h 步长，单日总和 <= 24h） */
    private BigDecimal hours;
    /** 当日分任务产量（选填，非负） */
    private BigDecimal yieldQty;
    /** 上班打卡时间（精确到秒） */
    private LocalDateTime clockInAt;
    /** 下班打卡时间（精确到秒） */
    private LocalDateTime clockOutAt;
    /** 6 色出勤状态: normal / late / miss / leave / absent / rest */
    private String attendanceStatus;
    /** 审批状态: draft / pending / approved / rejected */
    private String approvalStatus;
    /** 驳回原因 */
    private String rejectReason;
    /** 录入入口: batch / calendar / clock_out / detail / web_punch */
    private String source;
    /** 审批人用户 ID */
    private Long approvedBy;
    /** 审批时间 */
    private LocalDateTime approvedAt;
    /** 生效入账时间（通过即写入） */
    private LocalDateTime postedAt;
}
