package com.jc.oa.baseoperating.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.math.BigDecimal;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 基地门户极简排班表实体（V493 / 06 号工单）。
 */
@Getter
@Setter
@TableName("base_portal_schedule")
public class BasePortalScheduleEntity extends BaseEntity {

    /** 隔离区编码（固定 2 = 基地经营） */
    private Integer zone;

    /** 基地 id */
    private Long baseId;

    /** 执行人 sys_user id */
    private Long userId;

    /** 排班日期 */
    private LocalDate scheduleDate;

    /** 班次编码: day / early / late / rest */
    private String shiftCode;

    /** 当日排班应出勤工时（小时） */
    private BigDecimal plannedHours;
}
