package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveTypeEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_leave_type mapper —— 单表 wrapper (红线 D19); 假种码查重走 code 等值
 * (partial unique 兜底)。
 */
@Mapper
public interface AttendanceLeaveTypeMapper extends BaseMapper<AttendanceLeaveTypeEntity> {
}
