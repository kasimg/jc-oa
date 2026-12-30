package com.jc.oa.hros.personnel.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.hros.personnel.PersonnelConstants;
import com.jc.oa.hros.personnel.entity.PersonnelEmployeeEntity;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

/** hros_employee mapper —— 单表条件查/CRUD 走 wrapper 链式 (红线 D19); 状态聚合计数一条 @Select。 */
@Mapper
public interface PersonnelEmployeeMapper extends BaseMapper<PersonnelEmployeeEntity> {

    /** 人员状态统计行 (按状态计数; 软删行不进; 出行档由统计用状态清单五档裁) */
    record StatusCountRow(int workStatus, long cnt) {
    }

    /** 员工统计卡聚合行 (全部计数限在册 1/2/3, 与花名册 tab 口径一致) */
    record RosterStatsRow(long onDuty, long fullTime, long intern, long other,
            long formal, long probation, long preLeave) {
    }

    /** 状态分布聚合 (多表聚合禁 wrapper, 红线 D19: @Select 注解 SQL) */
    @Select("""
        select work_status, count(*) as cnt
        from hros_employee
        where deleted = false
        group by work_status
        """)
    List<StatusCountRow> countByStatus();

    /** 员工统计卡: 在册范围内按用工性质与在职状态切片 (visibleIds = 组织数据域员工白名单, null 不受限;
     *  空集由调用方先短路不进 SQL —— 与花名册列表 id in 同一份白名单, 卡与列表同范围) */
    @Select("""
        <script>
        select
            count(*) filter (where work_status in (1, 2, 3)) as on_duty,
            count(*) filter (where work_status in (1, 2, 3) and work_type = 0) as full_time,
            count(*) filter (where work_status in (1, 2, 3) and work_type = 1) as intern,
            count(*) filter (where work_status in (1, 2, 3) and work_type in (2, 3, 4)) as other,
            count(*) filter (where work_status = 2) as formal,
            count(*) filter (where work_status = 1) as probation,
            count(*) filter (where work_status = 3) as pre_leave
        from hros_employee
        where deleted = false
        <if test='visibleIds != null'>
          and id in
          <foreach collection='visibleIds' item='vid' open='(' separator=',' close=')'>#{vid}</foreach>
        </if>
        </script>
        """)
    RosterStatsRow rosterStats(@Param(PersonnelConstants.PARAM_VISIBLE_IDS) Set<Long> visibleIds);

    /** 学历筛选: ov_education 单值与教育经历子表任一命中 (关系筛选, 红线 D19 一条 SQL) */
    @Select("""
        select e.id from hros_employee e
        where e.deleted = false and (
            e.ov_education = #{education}
            or exists (select 1 from hros_emp_education d
                       where d.employee_id = e.id and d.deleted = false
                         and d.education = #{education}))
        """)
    List<Long> employeeIdsByEducation(long education);

    /** 岗位 × 在职状态计数行 (岗位花名口径统计列的原料) */
    record PositionStatusRow(long positionId, int workStatus, long cnt) {
    }

    /**
     * 全量岗位 × 在职状态计数 (员工在职状态口径属人事域; 2026-11-07 数据域清欠期② K 型
     * 自 OrgEmployeeRefMapper 原样搬入, SQL 字面未动 —— 消费走 PersonnelHeadcountQuery 窗口;
     * work_status -1待入职/1试用/2正式/3待离职/4已离职, 口径见 WorkStatusEnum)。
     */
    @Select("""
        select position_id as position_id, work_status as work_status, count(*) as cnt
        from hros_employee
        where deleted = false and position_id is not null
        group by position_id, work_status
        """)
    List<PositionStatusRow> positionStatusCounts();

    /**
     * 该岗位在职员工数 (职级范围变更 relatedCount 口径: 试用/正式/待离职 = 1/2/3; 2026-11-07 数据域清欠期②
     * K 型自 OrgEmployeeRefMapper 原样搬入, SQL 字面未动 —— 消费走 PersonnelHeadcountQuery 窗口)。
     */
    @Select("""
        select count(*)
        from hros_employee
        where deleted = false and position_id = #{positionId} and work_status in (1, 2, 3)
        """)
    long countActiveByPosition(long positionId);

    /** 回收站还原: 只翻逻辑删位, 绕过 @TableLogic 的 selectById 查无语义 */
    @Update("update hros_employee set deleted = false, updated_at = now() where id = #{id} and deleted = true")
    void restoreById(Long id);

    /** 回收站 30 天到期: 物理删员工行 (相关单据由各域 mapper 同批清) */
    @Delete("delete from hros_employee where id = #{id}")
    void purgeById(Long id);
}
