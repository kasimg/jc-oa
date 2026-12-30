package com.jc.oa.ai.mapper;

import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Select;

/**
 * 员工池只读投影 (单表 join 无聚合, 钦定 *RefMapper 形态免登记): sys_user 主表 left join
 * hros_employee 取绑定档案 (软删档案不 join), 禁用/已删/供应商/演示账号均不进池。
 * 写死过滤 —— 展示名兜底口径同 approvalCandidates (nickname → emp_name → username)。禁写。
 */
@Mapper
public interface AiEmployeeRefMapper {

    /** 员工池投影行 (账号 + 显示名 + 绑定档案两列; 无档案绑定 employeeId/workStatus 为 null) */
    record EmployeeRow(Long userId, String username, String displayName, Long employeeId,
            Integer workStatus) {
    }

    /** 启用未删内部且非演示前缀账号, user_id 升序 (候选序即此序); 禁写 */
    @Select("""
        select u.id as user_id, u.username,
               coalesce(nullif(trim(u.nickname), ''), e.emp_name, u.username) as display_name,
               e.id as employee_id, e.work_status
        from sys_user u
        left join hros_employee e on e.sys_user_id = u.id and e.deleted = false
        where u.deleted = false and u.status = 0 and u.user_type = 0
          and (u.remark is null or u.remark not like #{demoPrefix} || '%')
        order by u.id
        """)
    List<EmployeeRow> employees(String demoPrefix);
}
