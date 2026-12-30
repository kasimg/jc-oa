package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceShiftEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_shift mapper —— 单表 wrapper (红线 D19); 班次名查重走 name 列等值
 * (partial unique 兜底, 编辑排除自身)。
 */
@Mapper
public interface AttendanceShiftMapper extends BaseMapper<AttendanceShiftEntity> {
}
