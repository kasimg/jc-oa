package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceDailyEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_daily mapper —— 日汇总分页/单行取数全部单表 wrapper (红线 D19;
 * 员工×日期唯一位由 partial unique 兜底, 重算 upsert 先查后写)。
 */
@Mapper
public interface AttendanceDailyMapper extends BaseMapper<AttendanceDailyEntity> {
}
