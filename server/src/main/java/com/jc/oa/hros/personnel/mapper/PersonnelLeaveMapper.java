package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.entity.PersonnelLeaveEntity;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee_leave mapper —— 单表 CRUD 走 wrapper 链式; 回收站到期随员工物理清。
 * 数据域清欠期② K 型收编 (2026-11-07): 「已确认离职单最早最后工作日」(min(leave_date),
 * 过滤条件逐字 = deleted = false and confirm_status = 1) 是人事口径, 两条只读 SQL 落此单源,
 * 经 {@link com.jc.oa.hros.personnel.service.PersonnelLeaveDateQuery} 窗口暴露 ——
 * 原考勤侧 AttendanceEmployeeRefMapper 的相关子查询随迁。
 */
@Mapper
public interface PersonnelLeaveMapper extends BaseMapper<PersonnelLeaveEntity> {

    @Delete("delete from hros_employee_leave where employee_id = #{employeeId}")
    void purgeByEmployeeId(Long employeeId);

    /** 已确认离职日行 (员工 id × 最早最后工作日; 无已确认单不在结果集) */
    record ConfirmedLastWorkDayRow(long employeeId, LocalDate leaveDate) {
    }

    /** 全部员工已确认离职单按员工取最早最后工作日 (全量 Map 源, 窗口折 Map) */
    @Select("""
        select employee_id, min(leave_date) as leave_date
        from hros_employee_leave
        where deleted = false and confirm_status = 1
        group by employee_id
        """)
    List<ConfirmedLastWorkDayRow> confirmedLastWorkDayRows();

    /** 单员工已确认离职最早最后工作日 (可空语义: 无已确认单 = null) */
    @Select("""
        select min(leave_date)
        from hros_employee_leave
        where employee_id = #{employeeId} and deleted = false and confirm_status = 1
        """)
    LocalDate confirmedLastWorkDayOf(long employeeId);
}
