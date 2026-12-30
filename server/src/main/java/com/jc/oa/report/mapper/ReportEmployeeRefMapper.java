package com.jc.oa.report.mapper;

import com.jc.oa.report.ReportConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * hros_employee 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写; 照 org OrgEmployeeRefMapper 先例)。用途:
 * ① 提醒/结算白名单豁免判定; ② 部门汇报可见子树折叠与部门列; ③ 白名单候选与目标资格校验。
 */
@Mapper
public interface ReportEmployeeRefMapper {

    /** 组织节点行 (部门子树 BFS + 部门名展示源) */
    record DeptRow(long id, Long parentId, String name) {
    }

    /** 员工账号 → 部门 (部门汇报可见集折叠源: 未删员工, 含历史离职者的旧汇报归属) */
    record ReporterDeptRow(long sysUserId, Long departmentId) {
    }

    /** 白名单候选员工 (在职, 姓名/工号/手机关键字) */
    record WhitelistCandidateRow(long employeeId, String empNo, String empName, String deptName) {
    }

    /** 白名单目标校验行 (须在职) */
    record WhitelistTargetRow(long employeeId, String empName) {
    }

    /** 全量未删组织节点 (子树 BFS + 部门名展示源) */
    @Select("select id, parent_id as parentId, name from hros_department where deleted = false")
    List<DeptRow> allDepartments();

    /** 员工账号 → 部门映射行 (部门汇报可见集折叠源) */
    @Select("""
            select sys_user_id as sysUserId, department_id as departmentId
              from hros_employee
             where deleted = false
               and sys_user_id is not null
               and department_id is not null
            """)
    List<ReporterDeptRow> reporterDepts();

    /** 白名单候选: 在职员工关键字搜索 (姓名/工号/手机), 倒序取前 N */
    @Select("""
            select e.id as employeeId,
                   e.emp_no as empNo,
                   e.emp_name as empName,
                   (select d.name
                      from hros_department d
                     where d.deleted = false and d.id = e.department_id
                     limit 1) as deptName
              from hros_employee e
             where e.deleted = false
               and e.work_status in (1, 2, 3)
               and (e.emp_name ilike #{pattern}
                    or e.emp_no ilike #{pattern}
                    or e.mobile ilike #{pattern})
             order by e.id desc
             limit #{limit}
            """)
    List<WhitelistCandidateRow> whitelistCandidates(
            @Param(ReportConstants.PARAM_PATTERN) String pattern,
            @Param(ReportConstants.PARAM_LIMIT) int limit);

    /** 白名单目标校验: 在册在职员工 (非在职/不存在 = null) */
    @Select("""
            select id as employeeId, emp_name as empName
              from hros_employee
             where id = #{employeeId}
               and deleted = false
               and work_status in (1, 2, 3)
            """)
    WhitelistTargetRow whitelistTarget(
            @Param(ReportConstants.PARAM_EMPLOYEE_ID) long employeeId);
}