package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceGroupEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_group mapper —— 分页/查重全部单表 wrapper (红线 D19);
 * 组名查重走 name 列等值 (partial unique 兜底, 编辑排除自身)。
 */
@Mapper
public interface AttendanceGroupMapper extends BaseMapper<AttendanceGroupEntity> {
}
