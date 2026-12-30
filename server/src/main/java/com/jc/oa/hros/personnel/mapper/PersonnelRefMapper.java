package com.jc.oa.hros.personnel.mapper;

import java.time.LocalDate;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 人事域对组织维表的只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影,
 * 写死 deleted 过滤, 禁写; 禁注入 org 域 mapper/entity —— 域边界由 DomainBoundaryTest 钉)。
 * 花名册拼部门链/岗位/职务/职级/职等/岗位类别, 编辑表单校验引用存在性, 均一次全量投影内存归并。
 */
@Mapper
public interface PersonnelRefMapper {

    /** 部门树行 (拼一级/二级/三级部门名) */
    record DepartmentRow(long id, Long parentId, String name) {
    }

    /** 岗位行 (岗位名/所属部门/岗位类别/默认职级) */
    record PositionRow(long id, String name, Long departmentId, Long jobTitleGroupId,
            Long defaultJobLevelId) {
    }

    /** 职级行 (名称 + 职等) */
    record JobLevelRow(long id, String name, Integer grade) {
    }

    /** 职务行 */
    record JobPositionRow(long id, String name) {
    }

    /** 岗位类别行 */
    record JobCategoryRow(long id, String name) {
    }

    /** 工作地点行 (花名册展示 + 编辑校验) */
    record WorkPlaceRow(long id, String name, String address) {
    }

    /** 部门负责人员工 id 行 (台账「直属上级」列派生源: 部门 leader_emp_id → 员工名) */
    record DepartmentLeaderRow(long id, Long leaderEmpId) {
    }

    /** 员工姓名行 (汇报上级/直属上级展示与校验) */
    record EmployeeNameRow(long id, String empName) {
    }

    /** 公司名单行 (导出文件名) */
    record CompanyRow(long id, String name) {
    }

    @Select("""
        select id, parent_id, name from hros_department where deleted = false
        """)
    List<DepartmentRow> departments();

    @Select("""
        select id, name, department_id, job_title_group_id, default_job_level_id
        from hros_position where deleted = false
        """)
    List<PositionRow> positions();

    @Select("""
        select id, name, grade from hros_job_level where deleted = false
        """)
    List<JobLevelRow> jobLevels();

    @Select("""
        select id, name from hros_job_position where deleted = false
        """)
    List<JobPositionRow> jobPositions();

    @Select("""
        select id, name from hros_job_category where deleted = false
        """)
    List<JobCategoryRow> jobCategories();

    @Select("""
        select id, name, address from hros_work_place where deleted = false
        """)
    List<WorkPlaceRow> workPlaces();

    @Select("""
        select id, leader_emp_id from hros_department
        where deleted = false and leader_emp_id is not null
        """)
    List<DepartmentLeaderRow> departmentLeaders();

    @Select("""
        select id, emp_name from hros_employee where deleted = false
        """)
    List<EmployeeNameRow> employees();

    @Select("""
        select id, name from hros_org_company order by id limit 1
        """)
    CompanyRow company();

    // ==== 引用存在性 (全量编辑写路径用; 单表投影未删行; exists 改写 2026-11-07 数据域清欠期②,
    //      调用方只判存在不取计数, 结果与 count(*)==0 等价) ====

    @Select("""
        select exists(select 1 from hros_department where id = #{id} and deleted = false)
        """)
    boolean existsDepartment(long id);

    @Select("""
        select exists(select 1 from hros_position where id = #{id} and deleted = false)
        """)
    boolean existsPosition(long id);

    @Select("""
        select exists(select 1 from hros_job_position where id = #{id} and deleted = false)
        """)
    boolean existsJobPosition(long id);

    @Select("""
        select exists(select 1 from hros_job_level where id = #{id} and deleted = false)
        """)
    boolean existsJobLevel(long id);

    @Select("""
        select exists(select 1 from hros_work_place where id = #{id} and deleted = false)
        """)
    boolean existsWorkPlace(long id);

    @Select("""
        select count(*) from hros_employee where id = #{id} and deleted = false
        """)
    long countEmployee(long id);

    /** 合同到期区间筛选: 员工 id 集 (合同结束日闭区间; 只读投影, 禁写) */
    @Select("""
        select distinct c.employee_id from hros_emp_contract c
        where c.deleted = false and c.end_date between #{from} and #{to}
        """)
    List<Long> employeeIdsByContractEnd(LocalDate from, LocalDate to);
}
