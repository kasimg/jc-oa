package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 排班矩阵 (V148 hros_att_schedule): 员工×日期×班次, 一人一日一班 (partial unique 兜底),
 * 重铺幂等 upsert。排班制组 (attendance_type=2) 的日结班次锚; 固定制组不消费。
 */
@Getter
@Setter
@TableName("hros_att_schedule")
public class AttendanceScheduleEntity extends BaseEntity {

    /** 员工 (hros_employee) */
    private Long employeeId;

    /** 排班日 */
    private LocalDate workDate;

    /** 班次 (hros_att_shift; 休息班=当日休) */
    private Long shiftId;

    /** 派班组快照 (hros_att_group) */
    private Long groupId;

    /** 来源 (1手动排班/2周期计划铺排/3调换班/4App自助选班/5Excel导入) */
    private Integer source;
}
