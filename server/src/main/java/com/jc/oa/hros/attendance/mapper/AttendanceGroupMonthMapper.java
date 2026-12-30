package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_group_month mapper —— 单表 wrapper 读写 (红线 D19; 按组+年月查行用
 * selectOne + {@link com.jc.oa.common.base.OaConstants#SQL_LIMIT_ONE})。
 * 未删行内 (group_id, stat_year, stat_month) 唯一由 V292 partial unique 兜底。
 */
@Mapper
public interface AttendanceGroupMonthMapper extends BaseMapper<AttendanceGroupMonthEntity> {
}