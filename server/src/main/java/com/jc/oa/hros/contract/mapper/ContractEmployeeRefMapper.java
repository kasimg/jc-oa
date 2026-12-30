package com.jc.oa.hros.contract.mapper;

import com.jc.oa.hros.contract.ContractConstants;
import java.time.LocalDate;
import java.util.List;
import java.util.Set;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * 合同族跨表只读反查 (红线 D19b)。钦定投影形态免登记: 本文件无跨域写; 跨域表
 * (hros_employee / hros_department / hros_position / hros_employee_leave) 只出现在
 * 无聚合的语句里, 聚合只算本域 hros_emp_contract, Java 按 employeeId 合并。
 * 分页在 SQL 里完成 (limit/offset), total 用同条件无聚合 id/行查询数出。
 */
@Mapper
public interface ContractEmployeeRefMapper {

    /** 员工投影行 (签订校验与列表拼列共用) */
    record EmployeeRow(long id, String empName, String empNo, String mobile, Long departmentId,
            Long positionId, Integer workStatus, Integer workType) {
    }

    /** 维表名称行 (部门/岗位批量拼列) */
    record NameRow(long id, String name) {
    }

    /** 未签页行 (员工 + 部门/岗位名拼列; 末次合同结束日由 lastContractEndDates 拼装) */
    record NotSignedPageRow(long employeeId, String empName, String empNo, LocalDate hireDate,
            Integer workStatus, Integer workType, String departmentName, String positionName) {
    }

    /** 未签列表行 (拼装后展示形态) */
    record NotSignedRow(long employeeId, String empName, String empNo, LocalDate hireDate,
            Integer workStatus, Integer workType, String departmentName, String positionName,
            LocalDate lastContractEndDate) {
    }

    /** 待解除页行 (待离职员工 + 离职日; 合同汇总由 contractAggregates 按 employeeId 拼装) */
    record NeedTerminatePageRow(long employeeId, String empName, String empNo, LocalDate leaveDate) {
    }

    /** 待解除列表行 (拼装后展示形态) */
    record NeedTerminateRow(long employeeId, String empName, String empNo, LocalDate leaveDate,
            long contractCount, LocalDate minContractEndDate, LocalDate maxContractEndDate) {
    }

    /** 本域合同按员工聚合行 (有效合同 = status 0/3 未删) */
    record ContractAggRow(long employeeId, long contractCount, LocalDate minEndDate,
            LocalDate maxEndDate) {
    }

    /** 员工末次合同结束日行 (含已过期历史合同) */
    record LastEndRow(long employeeId, LocalDate lastEndDate) {
    }

    /** 员工单查 (不含已删行: deleted=false, 查无 = null) */
    @Select("""
        select id, emp_name, emp_no, mobile, department_id, position_id, work_status, work_type
        from hros_employee
        where deleted = false and id = #{id}
        """)
    EmployeeRow findEmployee(@Param(ContractConstants.PARAM_ID) Long id);

    /** 批量员工投影 (列表拼名拼部门用; 空集合调用方先短路) */
    @Select("""
        <script>
        select id, emp_name, emp_no, mobile, department_id, position_id, work_status, work_type
        from hros_employee
        where deleted = false and id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<EmployeeRow> employeesByIds(@Param(ContractConstants.PARAM_IDS) List<Long> ids);

    /** 关键字命中员工 id (姓名/工号/手机模糊; 合同列表 keyword 过滤先折 id 集) */
    @Select("""
        select id from hros_employee
        where deleted = false
          and (emp_name like '%' || #{keyword} || '%'
               or emp_no like '%' || #{keyword} || '%'
               or mobile like '%' || #{keyword} || '%')
        """)
    List<Long> employeeIdsByKeyword(@Param(ContractConstants.PARAM_KEYWORD) String keyword);

    /** 部门名称批量拼列 (全量; 沙箱演示量级) */
    @Select("select id, name from hros_department where deleted = false")
    List<NameRow> departments();

    /** 岗位名称批量拼列 (全量; 沙箱演示量级) */
    @Select("select id, name from hros_position where deleted = false")
    List<NameRow> positions();

    /** 未签员工 id 全量 (在职 1/2 且无有效期覆盖今天的合同; total 底账, 顺序 = 页序) */
    @Select("""
        <script>
        select e.id from hros_employee e
        where e.deleted = false and e.work_status in (1, 2)
          and not exists (select 1 from hros_emp_contract c
                where c.employee_id = e.id and c.deleted = false and c.status in (0, 3)
                  and (c.end_date is null or c.end_date &gt;= #{today}))
        <if test='keyword != null'>
          and (e.emp_name like '%' || #{keyword} || '%'
               or e.emp_no like '%' || #{keyword} || '%'
               or e.mobile like '%' || #{keyword} || '%')
        </if>
        <if test='visibleIds != null'>
          and e.id in
          <foreach collection='visibleIds' item='vid' open='(' separator=',' close=')'>#{vid}</foreach>
        </if>
        order by e.hire_date desc, e.id desc
        </script>
        """)
    List<Long> notSignedEmployeeIds(@Param(ContractConstants.PARAM_TODAY) LocalDate today,
            @Param(ContractConstants.PARAM_KEYWORD) String keyword,
            @Param(ContractConstants.PARAM_VISIBLE_IDS) Set<Long> visibleIds);

    /** 未签列表页 (员工 + 部门/岗位名拼列; 无聚合: 末次结束日另查, 分页 limit/offset) */
    @Select("""
        <script>
        select e.id as employee_id, e.emp_name, e.emp_no, e.hire_date, e.work_status, e.work_type,
               d.name as department_name, p.name as position_name
        from hros_employee e
        left join hros_department d on d.id = e.department_id and d.deleted = false
        left join hros_position p on p.id = e.position_id and p.deleted = false
        where e.deleted = false and e.work_status in (1, 2)
          and not exists (select 1 from hros_emp_contract c
                where c.employee_id = e.id and c.deleted = false and c.status in (0, 3)
                  and (c.end_date is null or c.end_date &gt;= #{today}))
        <if test='keyword != null'>
          and (e.emp_name like '%' || #{keyword} || '%'
               or e.emp_no like '%' || #{keyword} || '%'
               or e.mobile like '%' || #{keyword} || '%')
        </if>
        <if test='visibleIds != null'>
          and e.id in
          <foreach collection='visibleIds' item='vid' open='(' separator=',' close=')'>#{vid}</foreach>
        </if>
        order by e.hire_date desc, e.id desc
        limit #{limit} offset #{offset}
        </script>
        """)
    List<NotSignedPageRow> pageNotSigned(@Param(ContractConstants.PARAM_TODAY) LocalDate today,
            @Param(ContractConstants.PARAM_KEYWORD) String keyword,
            @Param(ContractConstants.PARAM_VISIBLE_IDS) Set<Long> visibleIds,
            @Param(ContractConstants.PARAM_LIMIT) long limit,
            @Param(ContractConstants.PARAM_OFFSET) long offset);

    /** 未签列表按员工 id 集取行 (表头筛选分页后按 id 集回水, 无聚合) */
    @Select("""
        <script>
        select e.id as employee_id, e.emp_name, e.emp_no, e.hire_date, e.work_status, e.work_type,
               d.name as department_name, p.name as position_name
        from hros_employee e
        left join hros_department d on d.id = e.department_id and d.deleted = false
        left join hros_position p on p.id = e.position_id and p.deleted = false
        where e.deleted = false and e.id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<NotSignedPageRow> notSignedRowsByIds(@Param(ContractConstants.PARAM_IDS) List<Long> ids);

    /** 待解除列表按员工 id 集取行 (表头筛选分页后按 id 集回水, 无聚合) */
    @Select("""
        <script>
        select distinct e.id as employee_id, e.emp_name, e.emp_no, l.leave_date
        from hros_employee e
        join hros_employee_leave l on l.employee_id = e.id
             and l.deleted = false and l.confirm_status = 0
        where e.deleted = false and e.work_status = 3 and e.id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    List<NeedTerminatePageRow> needTerminateRowsByIds(@Param(ContractConstants.PARAM_IDS) List<Long> ids);

    /** 员工末次合同结束日 (本域聚合; 与 status 无关, 含过期历史) */
    @Select("""
        <script>
        select c.employee_id, max(c.end_date) as last_end_date
        from hros_emp_contract c
        where c.deleted = false and c.employee_id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        group by c.employee_id
        </script>
        """)
    List<LastEndRow> lastContractEndDates(@Param(ContractConstants.PARAM_IDS) List<Long> ids);

    /** 有有效合同 (status 0/3 未删) 的员工 id (本域; 待解除列表的前置键集) */
    @Select("""
        select distinct c.employee_id from hros_emp_contract c
        where c.deleted = false and c.status in (0, 3)
        """)
    List<Long> validContractEmployeeIds();

    /** 待解除行全量 (确认中待离职单 × 有有效合同的在职员工; distinct 保行唯一, total 底账) */
    @Select("""
        <script>
        select distinct e.id as employee_id, null as emp_name, null as emp_no, l.leave_date
        from hros_employee e
        join hros_employee_leave l on l.employee_id = e.id
             and l.deleted = false and l.confirm_status = 0
        where e.deleted = false and e.work_status = 3
          and e.id in
          <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        <if test='visibleIds != null'>
          and e.id in
          <foreach collection='visibleIds' item='vid' open='(' separator=',' close=')'>#{vid}</foreach>
        </if>
        order by l.leave_date asc, e.id asc
        </script>
        """)
    List<NeedTerminatePageRow> needTerminateAllRows(@Param(ContractConstants.PARAM_IDS) List<Long> ids,
            @Param(ContractConstants.PARAM_VISIBLE_IDS) Set<Long> visibleIds);

    /** 待解除列表页 (员工 + 离职日; 无聚合: 合同汇总另查, 分页 limit/offset) */
    @Select("""
        <script>
        select distinct e.id as employee_id, e.emp_name, e.emp_no, l.leave_date
        from hros_employee e
        join hros_employee_leave l on l.employee_id = e.id
             and l.deleted = false and l.confirm_status = 0
        where e.deleted = false and e.work_status = 3
          and e.id in
          <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        <if test='visibleIds != null'>
          and e.id in
          <foreach collection='visibleIds' item='vid' open='(' separator=',' close=')'>#{vid}</foreach>
        </if>
        order by l.leave_date asc, e.id asc
        limit #{limit} offset #{offset}
        </script>
        """)
    List<NeedTerminatePageRow> pageNeedTerminate(@Param(ContractConstants.PARAM_IDS) List<Long> ids,
            @Param(ContractConstants.PARAM_VISIBLE_IDS) Set<Long> visibleIds,
            @Param(ContractConstants.PARAM_LIMIT) long limit,
            @Param(ContractConstants.PARAM_OFFSET) long offset);

    /** 本域有效合同按员工聚合 (count/min/max; 待解除行的合同汇总) */
    @Select("""
        <script>
        select c.employee_id, count(c.id) as contract_count,
               min(c.end_date) as min_end_date, max(c.end_date) as max_end_date
        from hros_emp_contract c
        where c.deleted = false and c.status in (0, 3) and c.employee_id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        group by c.employee_id
        </script>
        """)
    List<ContractAggRow> contractAggregates(@Param(ContractConstants.PARAM_IDS) List<Long> ids);

    /** 在职员工 id (工作状态 1/2 未删; 异常合同数的员工域过滤键集) */
    @Select("""
        select e.id from hros_employee e
        where e.deleted = false and e.work_status in (1, 2)
        """)
    List<Long> onDutyEmployeeIds();

    /** 异常合同数 (员工在职但其合同已解除/终止; 本域计数, ids 由 onDutyEmployeeIds 供) */
    @Select("""
        <script>
        select count(*) from hros_emp_contract c
        where c.deleted = false and c.status in (1, 4) and c.employee_id in
        <foreach collection='ids' item='id' open='(' separator=',' close=')'>#{id}</foreach>
        </script>
        """)
    long countAbnormalContracts(@Param(ContractConstants.PARAM_IDS) List<Long> ids);
}
