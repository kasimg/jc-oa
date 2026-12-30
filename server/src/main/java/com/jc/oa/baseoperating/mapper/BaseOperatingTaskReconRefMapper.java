package com.jc.oa.baseoperating.mapper;

import com.jc.oa.baseoperating.BaseOperatingConstants;
import java.math.BigDecimal;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地经营任务考勤对照只读反查投影 (红线 19b: 禁写、无聚合，全表过滤 deleted = false)。
 */
@Mapper
public interface BaseOperatingTaskReconRefMapper {

    /** 考勤日结状态投影行 */
    record AttDailyRow(long employeeId, LocalDate workDate, Integer status) {
    }

    /** 考勤日调整投影行 (最新在前) */
    record AttAdjustRow(long id, long employeeId, LocalDate workDate, Integer adjustValue, String reason) {
    }

    /** 考勤排班投影行 */
    record AttScheduleRow(long employeeId, LocalDate workDate, Long shiftId, String shiftName) {
    }

    /** 考勤月报出勤天数投影行 */
    record AttMonthlyRow(long employeeId, BigDecimal attendDays) {
    }

    /** 员工所属考勤组投影行 */
    record AttGroupMemberRow(long employeeId, long groupId, String groupName, Integer attendanceType) {
    }

    /** 考勤日结状态 (指定区间) */
    @Select("""
            select employee_id as employeeId, work_date as workDate, status
              from hros_att_daily
             where deleted = false
               and work_date >= #{fromDate}
               and work_date <= #{toDate}
            """)
    List<AttDailyRow> attDailyRows(@Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);

    /** 考勤日级调整 (指定区间, id 降序确保最新在前) */
    @Select("""
            select id, employee_id as employeeId, work_date as workDate,
                   adjust_value as adjustValue, reason
              from hros_att_daily_adjust
             where work_date >= #{fromDate}
               and work_date <= #{toDate}
             order by id desc
            """)
    List<AttAdjustRow> attAdjustRows(@Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);

    /** 考勤排班记录 (指定区间, 含班次名) */
    @Select("""
            select s.employee_id as employeeId, s.work_date as workDate,
                   s.shift_id as shiftId, sh.name as shiftName
              from hros_att_schedule s
              left join hros_att_shift sh on sh.id = s.shift_id and sh.deleted = false
             where s.deleted = false
               and s.work_date >= #{fromDate}
               and s.work_date <= #{toDate}
            """)
    List<AttScheduleRow> attScheduleRows(@Param(BaseOperatingConstants.PARAM_FROM) LocalDate fromDate,
            @Param(BaseOperatingConstants.PARAM_TO) LocalDate toDate);

    /** 考勤月报出勤天数 */
    @Select("""
            select employee_id as employeeId, attend_days as attendDays
              from hros_att_monthly
             where deleted = false
               and stat_year = #{year}
               and stat_month = #{month}
            """)
    List<AttMonthlyRow> attMonthlyRows(@Param(BaseOperatingConstants.PARAM_YEAR) int year,
            @Param(BaseOperatingConstants.PARAM_MONTH) int month);

    /** 员工当前所属考勤组 */
    @Select("""
            select gm.employee_id as employeeId, g.id as groupId,
                   g.name as groupName, g.attendance_type as attendanceType
              from hros_att_group_member gm
              join hros_att_group g on g.id = gm.group_id and g.deleted = false
             where gm.deleted = false
            """)
    List<AttGroupMemberRow> attGroupMembers();

    /** 指定年月已封账考勤组 id 集 */
    @Select("""
            select group_id
              from hros_att_group_month
             where deleted = false
               and sealed = true
               and stat_year = #{year}
               and stat_month = #{month}
            """)
    List<Long> attSealedGroupIds(@Param(BaseOperatingConstants.PARAM_YEAR) int year,
            @Param(BaseOperatingConstants.PARAM_MONTH) int month);
}
