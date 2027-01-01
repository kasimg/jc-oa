package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地门户出勤时间月报单格改判留痕表实体（V493 / 06 号工单）。
 * 仅修改出勤状态与月报核定工时，绝不反写 base_portal_daily_entry 任务工时与产量/绩效。
 */
@Getter
@Setter
@TableName("base_portal_att_monthly_override")
public class BasePortalAttMonthlyOverrideEntity extends BaseEntity {

    /** 隔离区编码（固定 2 = 基地经营） */
    private Integer zone;

    /** 基地 id */
    private Long baseId;

    /** 执行人 sys_user id */
    private Long userId;

    /** 出勤日期 */
    private LocalDate entryDate;

    /** 6 色出勤状态: normal / late / miss / leave / absent / rest */
    private String attStatus;

    /** 月报核定出勤工时（0~24h，0.5h 步长） */
    private BigDecimal approvedHours;

    /** 改判原因（必填留痕） */
    private String overrideReason;

    /** 改判操作人 sys_user id */
    private Long operatorId;

    /** 改判操作人姓名 */
    private String operatorName;
}
