package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceMonthlyEntity;
import java.math.BigDecimal;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_att_monthly mapper —— 月行分页/单行取数全部单表 wrapper (红线 D19);
 * 员工×年月唯一位由 partial unique 兜底, 重算 upsert 先查后写 (对齐日结风格)。
 * 聚合单源 V199 起移至 Java (AttendanceMonthlyAggSupport 吃当月日结行): 迟到计次 G1 连续计数
 * 状态机不适合 SQL 表达, 月报各档一处算完。只读 hros_att_daily (同域), 不读打卡流水 ——
 * 双层派生链 punch→daily→monthly 单向, 日结未重算则月行相应缺 (先重算日结再重算月报)。
 */
@Mapper
public interface AttendanceMonthlyMapper extends BaseMapper<AttendanceMonthlyEntity> {

    /** 员工年度病假折天合计 (配给刀: 年假病假超档判定源; 月报派生列已按出勤日折天) */
    @Select("""
        select coalesce(sum(sick_leave_days), 0)
          from hros_att_monthly
         where deleted = false and employee_id = #{employeeId} and stat_year = #{statYear}
        """)
    BigDecimal sickLeaveDaysSumOf(@Param(AttendanceConstants.EMPLOYEE_ID) Long employeeId,
            @Param(AttendanceConstants.STAT_YEAR) int statYear);

    /** 假期月报全假种聚合 (V252 leave_breakdown) 是否含指定假种 (假种删除引用保护; 未删行) */
    @Select("""
        select count(*)
          from hros_att_monthly
         where deleted = false
           and leave_breakdown @> jsonb_build_array(jsonb_build_object('type', #{leaveType}))
        """)
    long countByLeaveBreakdownType(@Param(AttendanceConstants.LEAVE_TYPE) int leaveType);
}
