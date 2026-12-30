package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyAdjustLogEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_monthly_adjust_log mapper —— 单表 wrapper (红线 D19); append-only
 * (禁 UPDATE/DELETE, check-standards 表名尾缀拦)。
 */
@Mapper
public interface AttendanceMonthlyAdjustLogMapper
        extends BaseMapper<AttendanceMonthlyAdjustLogEntity> {
}
