package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceLeaveSchemaEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_leave_schema mapper —— 单表 wrapper (红线 D19);
 * 假种唯一走 leave_type 等值 (partial unique 兜底)。
 */
@Mapper
public interface AttendanceLeaveSchemaMapper extends BaseMapper<AttendanceLeaveSchemaEntity> {
}
