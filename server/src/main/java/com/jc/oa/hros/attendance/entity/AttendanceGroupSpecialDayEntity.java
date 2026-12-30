package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 组级特殊日期 (V144 hros_att_group_special_day): 组 × 日期 × 1无需打卡/2需打卡。
 * 日结判定优先级: 特殊日期 &gt; 全局节假日 &gt; 工作日位图 (单源 AttendanceCalendarService)。
 */
@Getter
@Setter
@TableName("hros_att_group_special_day")
public class AttendanceGroupSpecialDayEntity extends BaseEntity {

    /** 考勤组 (hros_att_group) */
    private Long groupId;

    /** 特殊日期 */
    private LocalDate specialDate;

    /** 类型 (AttendanceSpecialDayTypeEnum: 1无需打卡/2需打卡) */
    private Integer dayType;
}
