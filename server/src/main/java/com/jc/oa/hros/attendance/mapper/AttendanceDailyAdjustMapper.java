package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.entity.AttendanceDailyAdjustEntity;
import org.apache.ibatis.annotations.Mapper;

/**
 * 日级调整事实行 mapper (V242, 刀 E): append-only 表 —— 禁 UPDATE/DELETE (check-standards⑥),
 * 读侧只有「同键最新一条」与「区间/单键全量留痕」两种形态, 查询条件用方法引用 (红线 14)。
 */
@Mapper
public interface AttendanceDailyAdjustMapper extends BaseMapper<AttendanceDailyAdjustEntity> {
}
