package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import com.jc.oa.common.base.handler.JsonbTypeHandler;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 周期排班计划 (V148 hros_att_schedule_plan): 组×周循环班次序列 [shiftId×7]
 * (周一起, null=休), 生效起始日取其所在周一起铺; 铺排引擎把启用计划的未来区间
 * 物化到矩阵 (source=2)。
 */
@Getter
@Setter
@TableName(value = "hros_att_schedule_plan", autoResultMap = true)
public class AttendanceSchedulePlanEntity extends BaseEntity {

    /** 考勤组 (排班制组) */
    private Long groupId;

    /** 计划名 */
    private String name;

    /** 周循环班次序列 (JSON 数组 [shiftId×7], 周一起) */
    @TableField(value = "shift_seq", typeHandler = JsonbTypeHandler.class)
    private String shiftSeq;

    /** 生效起始日 (取其所在周一起铺) */
    private LocalDate startDate;

    /** 启用开关 */
    private Boolean enabled;
}
