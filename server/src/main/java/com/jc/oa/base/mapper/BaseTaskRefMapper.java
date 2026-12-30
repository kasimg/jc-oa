package com.jc.oa.base.mapper;

import com.jc.oa.base.BaseConstants;
import java.math.BigDecimal;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 基地任务行集查询 (本域 base_task × base_info × base_task_member, 跨域只读 left join prj_project 取项目名;
 * 禁写)。关系查询一条 SQL 放消费域 (红线 19b); 数据域过滤 = deptIdsCsv; mine 视图 = 在册成员子查询。
 * 2026-11-07 数据域清欠期② 自 BaseTaskMapper.search / searchById 整条搬入 (SQL 不变), 消费 =
 * BaseTaskQueryService 列表/详情壳。
 */
@Mapper
public interface BaseTaskRefMapper {

    /** 任务行 (列表): 档案 + 计价组合/保底量 (V233 上提任务本体) + 项目编号/项目名 + 基地名
     *  (V221 自有列)/挂接节点可空 + taskType/pricingDetailId/calcPerf (V457); 月结进度与成员数由 QueryService 补 */
    record TaskListRow(long id, String projectCode, long baseId, String title, int status,
            String dataType, String unit, String stage, BigDecimal floorQty, BigDecimal estQty,
            Long leaderEmpId, String leaderName, String remark,
            String projectName, String baseName, Long deptId,
            String taskType, Long pricingDetailId, Boolean calcPerf) {
    }

    /**
     * 任务行集: projectId/baseId/status/leaderEmpId/taskType 任传; memberEmpId = 「我的任务」视图
     * (在册成员); deptIdsCsv = 数据域可见组织节点集 (null 不受限, 空串全拒, 未挂接行放行)。
     */
    @Select("""
            select t.id, p.code as projectCode, t.base_id, t.title, t.status,
                   t.data_type as dataType, t.unit, t.stage,
                   t.floor_qty as floorQty, t.est_qty as estQty, t.leader_emp_id as leaderEmpId,
                   t.leader_name as leaderName, t.remark,
                   p.name as projectName, b.name as baseName, b.dept_id as deptId,
                   t.task_type as taskType, t.pricing_detail_id as pricingDetailId, t.calc_perf as calcPerf
              from base_task t
              join base_info b on b.id = t.base_id and b.deleted = false
              left join prj_project p on p.id = t.project_id and p.deleted = false
             where t.deleted = false
               and (cast(#{projectId} as bigint) is null or t.project_id = #{projectId})
               and (cast(#{baseId} as bigint) is null or t.base_id = #{baseId})
               and (cast(#{status} as smallint) is null or t.status = #{status})
               and (cast(#{leaderEmpId} as bigint) is null or t.leader_emp_id = #{leaderEmpId})
               and (cast(#{taskType} as text) is null or t.task_type = #{taskType})
               and (cast(#{memberEmpId} as bigint) is null or exists (
                     select 1 from base_task_member m
                      where m.task_id = t.id and m.emp_id = #{memberEmpId}
                        and m.deleted = false and m.quit_date is null))
               and (cast(#{deptIdsCsv} as text) is null
                    or b.dept_id is null
                    or b.dept_id = any(string_to_array(#{deptIdsCsv}, ',')::bigint[]))
             order by t.id desc
            """)
    List<TaskListRow> search(@Param(BaseConstants.PARAM_PROJECT_ID) Long projectId,
            @Param(BaseConstants.PARAM_BASE_ID) Long baseId,
            @Param(BaseConstants.PARAM_STATUS) Integer status,
            @Param(BaseConstants.PARAM_LEADER_EMP) Long leaderEmpId,
            @Param("memberEmpId") Long memberEmpId,
            @Param(BaseConstants.PARAM_DEPT_IDS_CSV) String deptIdsCsv,
            @Param(BaseConstants.PARAM_TASK_TYPE) String taskType);

    /** 单任务行 (详情壳; 同 search join, 无筛选) */
    @Select("""
            select t.id, p.code as projectCode, t.base_id, t.title, t.status,
                   t.data_type as dataType, t.unit, t.stage,
                   t.floor_qty as floorQty, t.est_qty as estQty, t.leader_emp_id as leaderEmpId,
                   t.leader_name as leaderName, t.remark,
                   p.name as projectName, b.name as baseName, b.dept_id as deptId,
                   t.task_type as taskType, t.pricing_detail_id as pricingDetailId, t.calc_perf as calcPerf
              from base_task t
              join base_info b on b.id = t.base_id and b.deleted = false
              left join prj_project p on p.id = t.project_id and p.deleted = false
             where t.deleted = false and t.id = #{id}
            """)
    TaskListRow searchById(@Param(BaseConstants.PARAM_ID) long id);
}
