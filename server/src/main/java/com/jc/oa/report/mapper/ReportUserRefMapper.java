package com.jc.oa.report.mapper;

import com.jc.oa.report.ReportConstants;
import java.util.List;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;

/**
 * sys_user 只读反查投影 (红线 D19b: 跨域只读走消费域 *RefMapper, 单表投影 + 写死
 * deleted 过滤, 禁写; 照 task TaskUserRefMapper 先例)。
 * 用途: 汇报对象可用性判定 (未删启用账号 + 绑定在册员工) + 显示名快照 (经 WorkReportQueryService.people)。
 */
@Mapper
public interface ReportUserRefMapper {

    /** 人员投影行 (显示名 nickname 空折用户名; 缺行 = 不可用账号) */
    record PersonRow(long userId, String displayName) {
    }

    /**
     * 按 id 批量取人 (候选 / 默认保存 / 提交 / today 上下文共用同一可用性口径):
     * 未删启用账号且绑定在册员工 (hros_employee 未删, work_status 1~3);
     * 无档案 / 离职档案 / 停用账号 / 已删账号均不回行 (调用方按「缺行 = 不可用」判)。
     */
    @Select("""
            select u.id as userId,
                   coalesce(nullif(trim(u.nickname), ''), u.username) as displayName
              from sys_user u
             where u.deleted = false
               and u.status = 0
               and exists (select 1 from hros_employee e
                            where e.deleted = false
                              and e.sys_user_id = u.id
                              and e.work_status in (1, 2, 3))
               and u.id = any(string_to_array(#{userIdsCsv}, ',')::bigint[])
            """)
    List<PersonRow> people(@Param(ReportConstants.PARAM_USER_IDS_CSV) String userIdsCsv);
}
