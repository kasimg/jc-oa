package com.jc.oa.project.mapper;

import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.jc.oa.project.ProjectConstants;
import com.jc.oa.project.entity.DailyReportEntity;
import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/** daily_report mapper (单表查走 wrapper; 物理删两口 —— 流水表墓碑止血, 留痕另有 append-only 表) */
@Mapper
public interface DailyReportMapper extends BaseMapper<DailyReportEntity> {

    /** 物理删汇总行 (同天覆盖删旧轨; supplier_id IS NULL 单轨, 语义与原 deleteById 等价但不再留墓碑) */
    @Delete("delete from daily_report where project_id = #{pid} and report_date = #{date} and supplier_id is null")
    int deletePhysicalSummary(@Param(ProjectConstants.PID) long pid, @Param(ProjectConstants.DATE) LocalDate date);

    /** 物理删整天 (日报删除口; 日报页签一天一行, legacy 供应商行连带清干净) */
    @Delete("delete from daily_report where project_id = #{pid} and report_date = #{date}")
    int deletePhysicalDay(@Param(ProjectConstants.PID) long pid, @Param(ProjectConstants.DATE) LocalDate date);

    /** 存在过项目日报行 (含零量/旧供应商行): 所属客户锁定证据 */
    @Select("select exists(select 1 from daily_report where project_id = #{projectId})")
    boolean anyReport(@Param("projectId") long projectId);

    /** 有项目日报行的项目 id 集 (按给定项目过滤, 列表批量判锁) */
    @Select("""
        <script>
        select distinct project_id from daily_report where project_id in
        <foreach collection='projectIds' item='pid' open='(' separator=',' close=')'>#{pid}</foreach>
        </script>
        """)
    List<Long> projectIdsWithReport(@Param("projectIds") List<Long> projectIds);
}
