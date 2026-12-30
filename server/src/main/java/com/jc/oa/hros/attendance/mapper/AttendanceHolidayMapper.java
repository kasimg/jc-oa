package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceHolidayEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_holiday mapper —— 单表 wrapper (红线 D19); 日期查重走 holiday_date 等值
 * (partial unique 兜底)。
 */
@Mapper
public interface AttendanceHolidayMapper extends BaseMapper<AttendanceHolidayEntity> {
}
