package com.jc.oa.hros.org.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写; 照 AttendanceEmployeeRefMapper 先例)。组织域消费四处:
 * ① 删除预校验「有在职员工」存在性 (work_status 1/2/3, 已离职与未入职不算在职; 岗位在职人数等计数口径属人事域,
 *    经 OrgHeadcountQuery 咨询端口取数 (personnel 实现), 不在本 mapper —— 2026-11-07 数据域清欠期②);
 * ② 负责人/分管领导写口: 员工存在性 + 姓名/岗位快照;
 * ③ 架构图统计: 全量员工 (id/部门/岗位/在职状态) 一次投影, 部门人数与负责人兼任补计在内存算;
 * ④ 合并前不读员工明细 —— 员工部门归属的跨域写走人事域事件监听, 不在本 mapper;
 * ⑤ 部门员工列表与批量调动预校验: 直属在职员工投影 / 全量在职投影, 仍只读。
 * 禁注入 personnel 域 mapper/entity。
 */
@Mapper
public interface OrgEmployeeRefMapper {

    /** 员工投影行 (id + 姓名 + 岗位; 供负责人姓名/职务快照) */
    record EmployeeRow(long employeeId, String empName, Long positionId) {
    }

    /** 架构图员工投影行 (部门/岗位/在职状态; 人数与负责人职务现算, 禁逐部门 N+1) */
    record ChartEmployeeRow(long employeeId, Long departmentId, Long positionId, int workStatus) {
    }

    /** 在职员工行 (部门员工列表 + 批量调动校验共用; 只出身份/归属/状态, 敏感列不收) */
    record ActiveEmployeeRow(long employeeId, String empNo, String empName, Long departmentId,
            Long positionId, Integer workStatus) {
    }

    /** 该部门直属在职员工 (试用/正式/待离职) 投影, id 升序 */
    @Select("""
        select id as employee_id, emp_no, emp_name, department_id, position_id, work_status
        from hros_employee
        where deleted = false and department_id = #{departmentId} and work_status in (1, 2, 3)
        order by id
        """)
    List<ActiveEmployeeRow> activeByDepartment(long departmentId);

    /**
     * 全量在职员工投影 (批量调动按入参 id 集合在内存过滤; 单条 SQL 免 in 动态拼接,
     * 组织域只校验「查到且在职」, 不改员工行本身 —— 改挂走人事域事件监听)。
     */
    @Select("""
        select id as employee_id, emp_no, emp_name, department_id, position_id, work_status
        from hros_employee
        where deleted = false and work_status in (1, 2, 3)
        """)
    List<ActiveEmployeeRow> activeEmployees();

    /** 该部门有在职员工 (试用/正式/待离职 = 1/2/3, §7.1 删除预校验 30003 语义;
     *  exists 改写 2026-11-07 数据域清欠期②: 调用方只判存在, 结果与 count(*)>0 等价) */
    @Select("""
        select exists(select 1
        from hros_employee
        where deleted = false and department_id = #{departmentId} and work_status in (1, 2, 3))
        """)
    boolean existsActiveByDepartment(long departmentId);

    /** 员工存在性 + 姓名/岗位快照 (未删行; 可空语义: null = 查无, 调用方折 ORG-1056) */
    @Select("""
        select id as employee_id, emp_name, position_id
        from hros_employee
        where deleted = false and id = #{employeeId}
        order by id
        limit 1
        """)
    EmployeeRow findById(long employeeId);

    /**
     * 架构图员工全量投影 (未删行, 含离职/待入职 —— 负责人职务快照仍需非在职行;
     * 在职人数过滤按 ACTIVE_WORK_STATUSES 在服务层做, 状态口径单源在常量)。
     */
    @Select("""
        select id as employee_id, department_id, position_id, work_status
        from hros_employee
        where deleted = false
        """)
    List<ChartEmployeeRow> chartEmployeeRows();
}
