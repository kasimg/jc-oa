package com.jc.oa.task.mapper;

import com.jc.oa.task.TaskConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user / 员工部门只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写)。任务域两个用途: ① 下发时目标人存在性与启用位校验 + 显示名/部门名快照;
 * ② 提醒扫描时目标人是否仍可登录 (停用号不推, 只作废计划行)。
 */
@Mapper
public interface TaskUserRefMapper {

    /** 目标人投影行 (显示名 nickname 空折用户名; deptName 可空 = 无员工档案/未挂部门) */
    record PersonRow(long userId, String displayName, boolean enabled, String deptName) {
    }

    /**
     * 按 id 批量取人 (下发校验与快照单源): 部门名走标量子查询 (一人一档),
     * 免多档案用户把行数放大; 已删账号不回行 (调用方按「缺行 = 不可用」判)。
     */
    @Select("""
            select u.id as userId,
                   coalesce(nullif(trim(u.nickname), ''), u.username) as displayName,
                   u.status = 0 as enabled,
                   (select d.name
                      from hros_employee e
                      join hros_department d on d.deleted = false and d.id = e.department_id
                     where e.deleted = false and e.sys_user_id = u.id
                     limit 1) as deptName
              from sys_user u
             where u.deleted = false
               and u.id = any(string_to_array(#{userIdsCsv}, ',')::bigint[])
            """)
    List<PersonRow> people(@Param(TaskConstants.PARAM_USER_IDS_CSV) String userIdsCsv);

    /** 目标人是否仍可登录 (未删 + 启用; 提醒扫描用, true = 在册可登录) */
    @Select("""
            select exists(select 1 from sys_user
             where deleted = false and status = 0 and id = #{userId})
            """)
    boolean activeUserExists(@Param(TaskConstants.PARAM_USER_ID) long userId);
}
