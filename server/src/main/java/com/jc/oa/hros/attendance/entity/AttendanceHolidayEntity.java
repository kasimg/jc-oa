package com.jc.oa.hros.attendance.entity;

import com.baomidou.mybatisplus.annotation.TableName;
import com.jc.oa.common.base.BaseEntity;
import java.time.LocalDate;
import lombok.Getter;
import lombok.Setter;

/**
 * 全局法定节假日 (V144 hros_holiday): 日期 × 1休/2班 + 名称。
 * 日结引擎统一引用; 演示种子仅休日不含调休班日 (V144 注释, 非法定口径声明)。
 */
@Getter
@Setter
@TableName("hros_holiday")
public class AttendanceHolidayEntity extends BaseEntity {

    /** 节假日日期 (未删行内唯一, DB partial unique 兜底) */
    private LocalDate holidayDate;

    /** 类型 (AttendanceHolidayTypeEnum: 1休/2班) */
    private Integer dayType;

    /** 名称 (如「春节」, 可空) */
    private String name;
}
