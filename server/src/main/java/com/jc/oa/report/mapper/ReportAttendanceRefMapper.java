package com.jc.oa.report.mapper;

import com.jc.oa.report.ReportConstants;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 考勤域只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 禁写)。
 * 工作汇报统计两个消费: ① 全局节假日 (hros_holiday, 日期 × dayType) —— 工作日判定
 * 用全局日历口径, 不逐考勤组 (统计必须全公司一把尺, 2026-11-03 划界);
 * ② 已批请假区间 (hros_approval_form form_type=9 status=2, 销假单失效 guard 与
 * AttendanceApprovalRefMapper 同口径) —— 请假覆盖周期开始日则该周期豁免应交。
 * 码值只读契约在本 SQL 注释钉死: form_type 9=请假 32=销假, status 2=已通过。
 */
@Mapper
public interface ReportAttendanceRefMapper {

    /** 节假日行 (date → dayType; 1休/2班, 值域钉 attendance AttendanceHolidayTypeEnum) */
    record HolidayRow(LocalDate holidayDate, int dayType) {
    }

    /** 已批请假区间行 (end_date 空按单日; sysUserId = hros_employee.sys_user_id 桥) */
    record LeaveRangeRow(long sysUserId, LocalDate startDate, LocalDate endDate) {
    }

    /** 月内全局节假日 (一次取全月, Java 组 Map; 避免逐日 N+1) */
    @Select("""
            select holiday_date as holidayDate, day_type as dayType
              from hros_holiday
             where deleted = false
               and holiday_date >= #{start} and holiday_date <= #{end}
            """)
    List<HolidayRow> holidays(@Param(ReportConstants.PARAM_START) LocalDate start,
            @Param(ReportConstants.PARAM_END) LocalDate end);

    /** 月内已批请假区间 (带销假失效 guard, 照 AttendanceApprovalRefMapper 同口径) */
    @Select("""
            select f.applicant_user_id as sysUserId, f.start_date, f.end_date
              from hros_approval_form f
              join hros_employee e on e.deleted = false and e.sys_user_id = f.applicant_user_id
             where f.deleted = false
               and f.form_type = 9
               and f.status = 2
               and f.start_date <= #{end}
               and (f.end_date is null or f.end_date >= #{start})
               and not exists (select 1 from hros_approval_form c
                               where c.deleted = false and c.form_type = 32 and c.status = 2
                                 and c.ext ->> 'originFormId' = f.id::text)
            """)
    List<LeaveRangeRow> leavesOverlapping(@Param(ReportConstants.PARAM_START) LocalDate start,
            @Param(ReportConstants.PARAM_END) LocalDate end);
}
