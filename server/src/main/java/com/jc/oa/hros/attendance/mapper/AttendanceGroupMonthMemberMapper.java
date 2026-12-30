package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceGroupMonthMemberEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * hros_att_group_month_member mapper —— 封账名单快照单表 wrapper 读写 (红线 D19)。
 * 未删行内 (group_month_id, employee_id) 唯一由 V292 partial unique 兜底。
 */
@Mapper
public interface AttendanceGroupMonthMemberMapper extends BaseMapper<AttendanceGroupMonthMemberEntity> {
}