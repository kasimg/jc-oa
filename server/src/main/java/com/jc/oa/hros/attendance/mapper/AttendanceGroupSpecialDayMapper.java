package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceGroupSpecialDayEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_group_special_day mapper —— 单表 wrapper (红线 D19);
 * 组×日期查重走 (group_id, special_date) 等值 (partial unique 兜底)。
 */
@Mapper
public interface AttendanceGroupSpecialDayMapper
        extends BaseMapper<AttendanceGroupSpecialDayEntity> {
}
