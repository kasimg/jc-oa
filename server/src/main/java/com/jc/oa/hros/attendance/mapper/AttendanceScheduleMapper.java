package com.jc.oa.hros.attendance.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.attendance.AttendanceConstants;
import com.jc.oa.hros.attendance.entity.AttendanceScheduleEntity;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;
import java.time.LocalDate;

/**
 * hros_att_schedule mapper —— 单表 wrapper (红线 D19);
 * 员工×日期唯一走等值查 (partial unique 兜底)。
 */
@Mapper
public interface AttendanceScheduleMapper extends BaseMapper<AttendanceScheduleEntity> {

    /**
     * 幂等铺位 (V148): 含已软删行的一体化复活+更新 —— 铺排/调换班对同一 (员工, 日期)
     * 反复覆盖, 若只走 MP selectOne+update, 已删行 update 后仍 deleted=true 等效丢失;
     * 本 SQL 无视逻辑删状态, 只复活同键最新一行 (多轮软删残留并存, 全量置活必撞
     * partial unique), 覆盖三字段; 影响行数 0 = 全新日期, 调用方落 insert。
     */
    @Update("""
        update hros_att_schedule
           set deleted = false, shift_id = #{shiftId}, group_id = #{groupId},
               source = #{source}, updated_at = now()
         where id = (select id from hros_att_schedule
                      where employee_id = #{employeeId} and work_date = #{workDate}
                      order by id desc limit 1)
        """)
    int revive(@Param(AttendanceConstants.EMPLOYEE_ID) Long employeeId,
            @Param(AttendanceConstants.WORK_DATE) LocalDate workDate,
            @Param("shiftId") Long shiftId, @Param("groupId") Long groupId,
            @Param("source") Integer source);

    /**
     * 清班 (软删) 并记来源 (2026-11-01 缺陷 F13): 手动清班记 1 —— 重铺据此认出「人工定的休息格」
     * 不再填回; 铺排休位记 2。只动活跃行 (无活跃行 = 无事可清)。
     */
    @Update("""
        update hros_att_schedule
           set deleted = true, source = #{source}, updated_at = now()
         where employee_id = #{employeeId} and work_date = #{workDate} and deleted = false
        """)
    int softClear(@Param(AttendanceConstants.EMPLOYEE_ID) Long employeeId,
            @Param(AttendanceConstants.WORK_DATE) LocalDate workDate,
            @Param("source") Integer source);

    /** 同键最新一行的来源 (含已清行; 无行 = null) —— 铺排防覆盖判定 (F13) */
    @Select("""
        select source from hros_att_schedule
         where employee_id = #{employeeId} and work_date = #{workDate}
         order by id desc limit 1
        """)
    Integer latestSource(@Param(AttendanceConstants.EMPLOYEE_ID) Long employeeId,
            @Param(AttendanceConstants.WORK_DATE) LocalDate workDate);
}
