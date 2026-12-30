package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendancePunchEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_punch mapper —— 流水分页/当日卡集/同刻查重全部单表 wrapper (红线 D19)。
 */
@Mapper
public interface AttendancePunchMapper extends BaseMapper<AttendancePunchEntity> {
}
